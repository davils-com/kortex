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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.access.Caller
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.cache.Snapshot
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Exclusive
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.server.PeerCertificate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Semaphore
import kotlin.time.TimeSource

internal class Desk<T>(
    private val resources: Resources<T>,
    private val kind: Kind<T>,
    private val authorizer: Authorizer,
    private val cache: Cache<T>,
    private val maxListed: Int = RegistryLimits.MAX_LISTED,
    private val watchers: Watchers = Watchers(),
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val fallbacks: Semaphore = Semaphore(FALLBACKS),
    private val exclusive: Exclusive<T>? = null,
) {
    private val pages: Pages<T> = Pages(nameOf = kind.nameOf, timeSource = timeSource)

    suspend fun list(
        limit: Int? = null,
        token: String? = null,
        minVersion: Long? = null,
    ): Outcome<Listed<T>, ControlPlaneFailure> = guarded(
        ControlPlaneVerb.LIST,
    ) { _ -> pagedOf(limit, token, minVersion) }

    suspend fun watch(after: Long?): Outcome<Flow<Change<T>>, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.WATCH) { known ->
            val certificate = currentPrincipal()?.run { attributes[PeerCertificate.SERIAL] }
            val slot = watchers.enter(service = known.id.text, instance = certificate.orEmpty())
            val changes = slot?.let { entered -> changesIn(entered, after) }
            changes?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(ControlPlaneFailure.Exhausted)
        }

    private fun changesIn(slot: WatchSlot, after: Long?): Flow<Change<T>> {
        val changes = cache.watch(after).takeIf { cache.isSynced } ?: resources.watch(after)
        val bounded = watchers.bounded(changes)
        return bounded.onStart { slot.start() }.onCompletion { _ -> watchers.leave(slot) }
    }

    private suspend fun pagedOf(
        limit: Int?,
        token: String?,
        minVersion: Long?,
    ): Outcome<Listed<T>, ControlPlaneFailure> {
        if (token == null) return firstPage(limit, minVersion)
        return pages.next(token, limit)
    }

    private suspend fun firstPage(limit: Int?, minVersion: Long?): Outcome<Listed<T>, ControlPlaneFailure> {
        val whole = cached(limit, minVersion) ?: fallback()
        return whole.map { listed -> pages.first(listed, limit) }
    }

    suspend fun whole(): Outcome<Listed<T>, ControlPlaneFailure> = cached(limit = maxListed) ?: fallback()

    private suspend fun fallback(): Outcome<Listed<T>, ControlPlaneFailure> {
        if (!fallbacks.tryAcquire()) return Outcome.Failure(ControlPlaneFailure.Unavailable)
        return try {
            resources.list()
        } finally {
            fallbacks.release()
        }
    }

    suspend fun get(name: String, minVersion: Long? = null): Outcome<T, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.GET) {
            cachedOf(name, minVersion) ?: resources.get(name).map { stored -> stored.resource }
        }

    private suspend fun cachedOf(name: String, minVersion: Long?): Outcome<T, ControlPlaneFailure>? {
        val snapshot = minVersion?.let { revision -> cache.reached(revision) } ?: return null
        val found = snapshot.items[name]
        val failure = ControlPlaneFailure.Unreadable.takeIf { name in snapshot.unreadable }
        return found?.let { resource -> Outcome.Success(resource) }
            ?: Outcome.Failure(failure ?: ControlPlaneFailure.Missing)
    }

    suspend fun put(
        name: String,
        resource: T,
        isConsistent: (T) -> Boolean = { _ -> true },
    ): Outcome<T, ControlPlaneFailure> = guarded(ControlPlaneVerb.PUT) {
        val isValid = kind.nameOf(resource) == name && isConsistent(resource)
        Outcome.Failure(ControlPlaneFailure.Invalid).takeUnless { isValid } ?: written(resource)
    }

    suspend fun replaced(
        name: String,
        resource: T,
        next: suspend (T?) -> Outcome<T, ControlPlaneFailure>,
    ): Outcome<T, ControlPlaneFailure> = guarded(ControlPlaneVerb.PUT) {
        val held = resources.get(name)
        val stored = held.getOrNull()?.resource
        val failure = held.failureOrNull()?.takeUnless { found -> found == ControlPlaneFailure.Missing }
        val isCurrent = stored == null || kind.versionOf(resource) == kind.versionOf(stored)
        val refusal = failure
            ?: ControlPlaneFailure.Invalid.takeIf { kind.nameOf(resource) != name }
            ?: ControlPlaneFailure.Conflict.takeUnless { isCurrent }
        refusal?.let { found -> Outcome.Failure(found) } ?: next(stored).flatMap { wanted -> written(wanted) }
    }

    private suspend fun written(resource: T): Outcome<T, ControlPlaneFailure> =
        exclusive?.put(resource) ?: resources.put(resource)

    suspend fun changed(name: String, verb: ControlPlaneVerb, change: (T) -> T?): Outcome<T, ControlPlaneFailure> =
        guarded(verb) {
            when (val found = resources.get(name)) {
                is Outcome.Success -> changedTo(change(found.value.resource))
                is Outcome.Failure -> found
            }
        }

    private suspend fun changedTo(next: T?): Outcome<T, ControlPlaneFailure> =
        next?.let { resource -> resources.put(resource) } ?: Outcome.Failure(ControlPlaneFailure.Conflict)

    suspend fun delete(
        name: String,
        version: Long?,
        isRemovable: (T) -> Boolean = { _ -> true },
    ): Outcome<Unit, ControlPlaneFailure> = guarded(ControlPlaneVerb.DELETE) {
        val held = resources.get(name).getOrNull()?.resource
        val isKept = held != null && !isRemovable(held)
        Outcome.Failure(ControlPlaneFailure.Conflict).takeIf { isKept } ?: resources.delete(name, version)
    }

    private suspend fun cached(limit: Int?, minVersion: Long? = null): Outcome<Listed<T>, ControlPlaneFailure>? {
        val revision = minVersion ?: resources.revision().getOrNull() ?: return null
        return cache.reached(revision)?.let { snapshot -> listedOf(snapshot, limit) }
    }

    private fun listedOf(snapshot: Snapshot<T>, limit: Int?): Outcome<Listed<T>, ControlPlaneFailure> {
        val items = snapshot.items.values.toList()
        val listed = Outcome.Success(Listed(items = items, revision = snapshot.revision))
        val isFitting = limit != null || items.size <= maxListed
        return listed.takeIf { isFitting } ?: Outcome.Failure(ControlPlaneFailure.Unavailable)
    }

    private suspend fun <R> guarded(
        verb: ControlPlaneVerb,
        block: suspend (Caller) -> Outcome<R, ControlPlaneFailure>,
    ): Outcome<R, ControlPlaneFailure> {
        val caller = authorizer.callerOf(currentPrincipal()?.id)
        val refusal = authorizer.refusalOf(caller, kind.name, verb)
        val allowed = caller?.takeIf { refusal == null }
        return allowed?.let { found -> block(found) } ?: Outcome.Failure(refusal ?: ControlPlaneFailure.Denied)
    }

    private companion object {
        private const val FALLBACKS: Int = 4
    }
}
