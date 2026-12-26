/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.job.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileLock
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.file.WriteMode
import com.davils.katalog.core.limit.FileLimits
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.readBytes
import com.davils.katalog.core.writeText
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.CoordinationNames
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.coordination.campaigned
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.bytestring.decodeToString
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class FileCoordination(
    private val files: FileSystem,
    private val places: Places,
    private val timeSource: TimeSource.WithComparableMarks,
    private val clock: Clock,
) : Coordination {
    private val guard: Mutex = Mutex()
    private val capacity: Int = files.mount(places.scheme)?.limits.capacity()
    private var term: FileTerm? = null

    suspend fun prepare(): FileFailure? {
        val created = listOf(places.records, places.claims).map { path -> files.createDirectory(path).failed() }
        val placed = files.writeText(path = places.guard, text = "", mode = WriteMode.CreateNew).failed()
        val unplaced = placed.takeUnless { found -> found == FileFailure.AlreadyExists }
        val unlisted = files.list(places.claims).failed()
        return (created + unplaced + unlisted).firstNotNullOfOrNull { found -> found }
    }

    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> = campaigned(
        ttl = ttl,
        timeSource = timeSource,
        clock = clock,
        acquire = { guard.withLock { acquired() } },
        release = { _ -> guard.withLock { released() } },
    )

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> = led(fence) { found ->
        found.expired(before = clock.now() - retention).forEach { path -> val _ = files.delete(path) }
        val isFull = found.size >= capacity
        unavailable.takeIf { isFull } ?: claimed(found, places.claim(key))
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> =
        when (val read = files.readBytes(path = places.record(key), length = RECORD_LENGTH)) {
            is FileResult.Success -> {
                Outcome.Success(read.value.decodeToString())
            }

            is FileResult.Failure -> {
                Outcome.Success(null).takeIf { read.failure == FileFailure.NotFound } ?: unavailable
            }
        }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> = led(fence) { _ -> answered(replaced(places.record(key), value)) }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> =
        led(fence) { _ ->
            val failure = files.delete(places.record(key)).failed()
            answered(failure.takeUnless { found -> found == FileFailure.NotFound })
        }

    override fun toString(): String = "FileCoordination(${places.guard})"

    private suspend fun <T> led(
        fence: Fence,
        block: suspend (FileTerm) -> Outcome<T, CoordinationFailure>,
    ): Outcome<T, CoordinationFailure> = guard.withLock {
        val found = term?.takeIf { held -> held.isLed(fence) }
        found?.let { held -> block(held) } ?: Outcome.Failure(CoordinationFailure.Fenced)
    }

    private suspend fun claimed(found: FileTerm, path: Path): Outcome<Claim, CoordinationFailure> {
        val written = files.writeText(path = path, text = "", mode = WriteMode.CreateNew)
        if (written is FileResult.Success) found.keep(path, clock.now())
        val taken = Claim.TAKEN.takeIf { written.failed() == FileFailure.AlreadyExists }
        val claim = Claim.CLAIMED.takeIf { written is FileResult.Success } ?: taken
        return claim?.let { answer -> Outcome.Success(answer) } ?: unavailable
    }

    private suspend fun acquired(): Acquisition {
        val held = term?.takeIf { found -> found.lock.isHeld }
        if (held != null) return Acquisition.Held(held.fence)
        term = null
        return when (val locked = files.lock(path = places.guard, timeout = Duration.ZERO)) {
            is FileResult.Success -> begun(locked.value)
            is FileResult.Failure -> refusalOf(locked.failure)
        }
    }

    private suspend fun begun(lock: FileLock): Acquisition {
        val next = nextFence()
        val listed = files.list(places.claims) as? FileResult.Success
        val claims = listed?.run { value.map { entry -> entry.path to entry.attributes.modifiedAt } }
        if (next == null || claims == null) {
            lock.release()
            return Acquisition.Failed
        }
        term = FileTerm(lock = lock, fence = next, claims = claims)
        return Acquisition.Held(next)
    }

    private suspend fun nextFence(): Fence? {
        val read = files.readBytes(path = places.fence, length = FENCE_LENGTH)
        val known = (read as? FileResult.Success)?.run { value.decodeToString().toLongOrNull() }
        val last = known.takeIf { token -> token in tokens } ?: 0L.takeIf { read.failed() == FileFailure.NotFound }
        val next = last?.let { found -> Fence(found + 1L) }
        return next?.takeIf { fence -> replaced(places.fence, "${fence.token}") == null }
    }

    private suspend fun released() {
        val held = term ?: return
        term = null
        held.lock.release()
    }

    private suspend fun replaced(path: Path, text: String): FileFailure? {
        val written = files.writeText(places.temporary, text).failed()
        return written ?: files.move(source = places.temporary, target = path, isOverwriting = true).failed()
    }

    private companion object {
        private const val FENCE_LENGTH: Long = 20L
        private val tokens: LongRange = 1L..<Long.MAX_VALUE
        private const val RECORD_LENGTH: Long = CoordinationNames.MAX_VALUE_LENGTH * 4L + 1L
        private val unavailable: Outcome.Failure<CoordinationFailure> =
            Outcome.Failure(CoordinationFailure.Unavailable)

        private fun FileLimits?.capacity(): Int {
            val listed = this?.maxEntries ?: 1
            return listed.coerceAtMost(CoordinationNames.MAX_CLAIMS)
        }

        private fun FileResult<*>.failed(): FileFailure? = (this as? FileResult.Failure)?.failure

        private fun answered(failure: FileFailure?): Outcome<Unit, CoordinationFailure> =
            unavailable.takeIf { failure != null } ?: Outcome.Success(Unit)

        private fun refusalOf(failure: FileFailure): Acquisition {
            val isBusy = failure == FileFailure.Locked || failure is FileFailure.TimedOut
            return Acquisition.Refused.takeIf { isBusy } ?: Acquisition.Failed
        }
    }
}
