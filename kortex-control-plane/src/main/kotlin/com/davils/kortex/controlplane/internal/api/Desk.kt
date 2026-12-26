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
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.access.Access
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.cache.Snapshot
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Exclusive
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.encoded
import com.davils.kortex.controlplane.internal.registry.unreadOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.server.PeerCertificate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
    private val pages: Pages<T> = Pages(
        nameOf = kind.nameOf,
        sizeOf = { resource -> kind.encoded(resource).size },
        timeSource = timeSource,
    )

    suspend fun list(
        limit: Int? = null,
        token: String? = null,
        minVersion: Long? = null,
    ): Outcome<Listed<T>, ControlPlaneFailure> = guarded(ControlPlaneVerb.LIST) { access ->
        pagedOf(access = access, limit = limit, token = token, minVersion = minVersion)
    }

    suspend fun watch(after: Long?): Outcome<Flow<Change<T>>, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.WATCH) { access ->
            Outcome.Failure(ControlPlaneFailure.Unavailable).takeIf { cache.isOutdated } ?: entered(access, after)
        }

    private suspend fun entered(access: Access, after: Long?): Outcome<Flow<Change<T>>, ControlPlaneFailure> {
        val certificate = currentPrincipal()?.run { attributes[PeerCertificate.SERIAL] }
        val entering = watchers.takeUnless { cache.isFull }
        val slot = entering?.enter(service = access.caller.id.text, instance = certificate.orEmpty())
        val changes = slot?.let { entered -> changesIn(entered, access, after) }
        return changes?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(ControlPlaneFailure.Exhausted)
    }

    private fun changesIn(slot: WatchSlot, access: Access, after: Long?): Flow<Change<T>> {
        val changes = flow {
            val cancelled = flowOf(Change.Cancelled(revision = 0L)).takeIf { isAheadOfEtcd(after) }
            emitAll(cancelled ?: cache.watch(after).takeIf { cache.isSynced } ?: resources.watch(after))
        }
        val scoped = scopedTo(access).watched(changes)
        val bounded = watchers.bounded(scoped)
        return bounded.onStart { slot.start() }.onCompletion { _ -> watchers.leave(slot) }
    }

    private suspend fun isAheadOfEtcd(after: Long?): Boolean {
        val start = after?.takeIf { seen -> seen > cache.snapshot.revision } ?: return false
        val latest = resources.revision().getOrNull()
        return latest != null && latest < start
    }

    private fun scopedTo(access: Access): Scoped<T> = Scoped(kind = kind, authorizer = authorizer, access = access)

    private suspend fun pagedOf(
        access: Access,
        limit: Int?,
        token: String?,
        minVersion: Long?,
    ): Outcome<Listed<T>, ControlPlaneFailure> {
        if (token == null) return firstPage(access, limit, minVersion)
        val scoped = scopedTo(access)
        return pages.next(token = token, limit = limit, scope = access.scope) { revision ->
            wholeAt(revision).map(scoped::listed)
        }
    }

    private suspend fun firstPage(
        access: Access,
        limit: Int?,
        minVersion: Long?,
    ): Outcome<Listed<T>, ControlPlaneFailure> {
        val whole = cached(limit, minVersion) ?: fallback { resources.list() }
        val scoped = scopedTo(access)
        return whole.map { listed ->
            pages.first(listed = scoped.listed(listed), limit = limit, scope = access.scope)
        }
    }

    suspend fun whole(): Outcome<Listed<T>, ControlPlaneFailure> =
        cached(limit = maxListed) ?: fallback { resources.list() }

    suspend fun wholeAt(revision: Long): Outcome<Listed<T>, ControlPlaneFailure> {
        val current = cache.snapshot.takeIf { found -> found.isSynced && found.revision == revision }
        return current?.let { snapshot -> listedOf(snapshot, limit = maxListed) }
            ?: fallback { resources.listAt(revision) }
    }

    private suspend fun fallback(
        read: suspend () -> Outcome<Listed<T>, ControlPlaneFailure>,
    ): Outcome<Listed<T>, ControlPlaneFailure> {
        if (!fallbacks.tryAcquire()) return Outcome.Failure(ControlPlaneFailure.Unavailable)
        return try {
            read()
        } finally {
            fallbacks.release()
        }
    }

    suspend fun get(name: String, minVersion: Long? = null): Outcome<T, ControlPlaneFailure> =
        guarded(ControlPlaneVerb.GET) { access ->
            val found = cachedOf(name, minVersion) ?: resources.get(name).map { stored -> stored.resource }
            val isHidden = found.getOrNull()?.let { resource -> !kind.isWithin(resource, access.scope) } == true
            Outcome.Failure(ControlPlaneFailure.Missing).takeIf { isHidden } ?: found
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
        val isCurrent = stored == null || kind.versionOf(resource) == kind.versionOf(stored)
        val refusal = unreadOf(held)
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
        val held = resources.get(name)
        val stored = held.getOrNull()?.resource
        val isKept = stored != null && !isRemovable(stored)
        val unread = unreadOf(held)?.takeUnless { failure -> failure == ControlPlaneFailure.Unreadable }
        val refusal = unread ?: ControlPlaneFailure.Conflict.takeIf { isKept }
        refusal?.let { found -> Outcome.Failure(found) } ?: resources.delete(name, version)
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
        block: suspend (Access) -> Outcome<R, ControlPlaneFailure>,
    ): Outcome<R, ControlPlaneFailure> {
        val caller = authorizer.callerOf(currentPrincipal()?.id)
        return authorizer.accessOf(caller, kind.name, verb).flatMap { access -> block(access) }
    }

    private companion object {
        private const val FALLBACKS: Int = 4
    }
}
