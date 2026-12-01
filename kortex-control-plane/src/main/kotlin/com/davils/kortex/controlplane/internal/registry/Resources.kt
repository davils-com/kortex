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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.watch.WatchEvent
import com.davils.kvant.core.watch.WatchEventType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transform
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.json.Json

private val json: Json = Json { ignoreUnknownKeys = true }

internal class Resources<T>(
    private val client: EtcdClient,
    private val kind: Kind<T>,
    private val maxListed: Int = RegistryLimits.MAX_LISTED,
) {
    suspend fun list(): Outcome<Listed<T>, ControlPlaneFailure> = attempt { listed() }.then { found ->
        val isBounded = found.items.size <= maxListed
        Outcome.Success(found).takeIf { isBounded } ?: Outcome.Failure(ControlPlaneFailure.Unavailable)
    }

    suspend fun get(name: String): Outcome<Stored<T>, ControlPlaneFailure> = attempt {
        client.kv
            .get(kind.keyOf(name))
            .kvs
            .firstOrNull()
    }.then { found ->
        foundOrMissing(found?.let(::storedOf))
    }

    suspend fun put(resource: T, lease: Long = NO_LEASE, fence: Fence? = null): Outcome<T, ControlPlaneFailure> {
        val key = kind.keyOf(kind.nameOf(resource))
        val encoded = json.encodeToString(kind.serializer, kind.versioned(resource, null)).encodeToByteString()
        if (encoded.size > RegistryLimits.MAX_VALUE_BYTES) return Outcome.Failure(ControlPlaneFailure.Invalid)
        val version = kind.versionOf(resource)
        val written = attempt {
            client.kv.txn {
                whenever {
                    if (version == null) createRevision(key) eq ABSENT
                    version?.let { known -> modRevision(key) eq known }
                    fence?.run { holds() }
                }
                then { put(key, encoded) { this.lease = lease } }
            }
        }
        return written.then { done ->
            val stored = kind.versioned(resource, done.header.revision)
            Outcome.Success(stored).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    suspend fun delete(name: String, version: Long?, fence: Fence? = null): Outcome<Unit, ControlPlaneFailure> {
        val key = kind.keyOf(name)
        val found = attempt {
            client.kv
                .get(key)
                .kvs
                .firstOrNull()
        }
        return found.then { kept ->
            kept?.let { present -> removed(present, version ?: present.modRevision, fence) }
                ?: Outcome.Failure(ControlPlaneFailure.Missing)
        }
    }

    fun watch(after: Long?): Flow<Change<T>> {
        val responses = client.watcher.watch(kind.prefix) {
            prefix()
            after?.let { revision -> startRevision = revision + 1 }
        }
        val changes = responses.transform { response ->
            response.events.mapNotNull(::changeOf).forEach { change -> emit(change) }
        }
        return changes.catch { cause ->
            if (cause !is EtcdException) throw cause
            emit(Change.Cancelled(revision = CANCELLED))
        }
    }

    private suspend fun listed(): Listed<T> {
        val counted = client.kv.get(kind.prefix) {
            prefix()
            isCountOnly = true
        }
        val revision = counted.header.revision
        val values = client.kv.list(kind.prefix) {
            this.revision = revision
            pageSize = RegistryLimits.PAGE_SIZE
        }
        val bounded = values.take(maxListed + 1).toList()
        return Listed(items = bounded.mapNotNull(::resourceOf), revision = revision)
    }

    private suspend fun removed(found: KeyValue, expected: Long, fence: Fence?): Outcome<Unit, ControlPlaneFailure> {
        val removal = attempt {
            client.kv.txn {
                whenever {
                    modRevision(found.key) eq expected
                    fence?.run { holds() }
                }
                then { delete(found.key) }
            }
        }
        return removal.then { done ->
            Outcome.Success(Unit).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    private fun changeOf(event: WatchEvent): Change<T>? = when (event.type) {
        WatchEventType.PUT -> resourceOf(event.kv)?.let { resource ->
            Change.Put(revision = event.kv.modRevision, resource = resource)
        }

        WatchEventType.DELETE -> Change.Deleted(revision = event.kv.modRevision, name = kind.resourceOf(event.kv.key))
    }

    private fun storedOf(found: KeyValue): Stored<T>? = resourceOf(found)?.let { resource ->
        Stored(resource = resource, lease = found.lease.takeIf { lease -> lease != NO_LEASE })
    }

    private fun resourceOf(found: KeyValue): T? {
        val decoded = contained { json.decodeFromString(kind.serializer, found.value.toByteArray().decodeToString()) }
        return decoded.getOrNull()?.let { resource -> kind.versioned(resource, found.modRevision) }
    }

    private companion object {
        private const val ABSENT: Long = 0L
        private const val CANCELLED: Long = 0L
        private const val NO_LEASE: Long = 0L
    }
}

private fun <R> foundOrMissing(found: R?): Outcome<R, ControlPlaneFailure> =
    found?.let { kept -> Outcome.Success(kept) } ?: Outcome.Failure(ControlPlaneFailure.Missing)
