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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane.internal.cache

import com.davils.kore.core.failure.attempted
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.changeOf
import com.davils.kortex.controlplane.internal.registry.decode
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.namespace.Namespace
import com.davils.kvant.sync.MirrorEvent
import com.davils.kvant.sync.mirror
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentHashMapOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class Cache<T>(
    private val namespace: Namespace,
    private val kind: Kind<T>,
    private val limits: CacheLimits = CacheLimits(),
) {
    private val lock: Mutex = Mutex()
    private val state: MutableStateFlow<Snapshot<T>> = MutableStateFlow(Snapshot.empty())
    private val subscribers: MutableSet<Subscriber<T>> = linkedSetOf()
    private val nudges: Channel<Unit> = Channel(Channel.CONFLATED)
    private val resynced: AtomicInt = AtomicInt(0)
    private val evicted: AtomicInt = AtomicInt(0)
    private val watching: AtomicInt = AtomicInt(0)

    val snapshot: Snapshot<T> get() = state.value

    val isSynced: Boolean get() = state.value.isSynced

    val resyncs: Int get() = resynced.load()

    val evictions: Int get() = evicted.load()

    val watchers: Int get() = watching.load()

    val kindName: String get() = kind.name.value

    suspend fun run(): Nothing {
        while (true) {
            attempted { follow() }
            lock.withLock { state.value = state.value.changed(isSynced = false) }
            delay(limits.resyncDelay)
        }
    }

    suspend fun reached(revision: Long): Snapshot<T>? {
        val current = state.value
        if (!current.isSynced || current.revision >= revision) return current.takeIf { current.isSynced }
        nudges.trySend(Unit)
        return withTimeoutOrNull(limits.listWait) {
            state.first { found -> found.isSynced && found.revision >= revision }
        }
    }

    fun watch(after: Long?): Flow<Change<T>> = flow {
        val subscriber = Subscriber<T>(limits.subscriberBuffer)
        val replay = lock.withLock { joined(subscriber, after) }
        replay?.let { changes -> followed(subscriber, changes) }
        emit(Change.Cancelled(revision = EXPIRED))
    }

    private suspend fun FlowCollector<Change<T>>.followed(subscriber: Subscriber<T>, replay: List<Change<T>>) {
        try {
            replay.forEach { change -> emit(change) }
            var isOpen = true
            while (isOpen) {
                val next = withTimeoutOrNull(limits.bookmarkInterval) { subscriber.changes.receiveCatching() }
                val bookmark = Change.Bookmark(revision = state.value.revision).takeIf { next == null }
                val change = next?.getOrNull() ?: bookmark
                change?.let { found -> emit(found) }
                isOpen = next?.isClosed != true
            }
        } finally {
            withContext(NonCancellable) { lock.withLock { left(subscriber) } }
        }
    }

    private suspend fun follow() {
        val loading = persistentHashMapOf<String, T>().builder()
        val events = namespace.mirror(kind.prefix) {
            isIsolated = true
            isProgressNotified = true
            maxKeys = limits.maxKeys
            progressRequests = nudges.receiveAsFlow()
        }
        events.collect { event -> on(event, loading) }
    }

    private suspend fun on(event: MirrorEvent, loading: PersistentMap.Builder<String, T>) {
        when (event) {
            is MirrorEvent.Loaded -> loaded(event.kv, loading)
            is MirrorEvent.History -> Unit
            is MirrorEvent.Synced -> synced(loading.build(), event.revision)
            is MirrorEvent.Changed -> kind.changeOf(event.event)?.let { change -> applied(change) }
            is MirrorEvent.Progress -> progressed(event.revision)
        }
    }

    private fun loaded(found: KeyValue, loading: PersistentMap.Builder<String, T>) {
        val resource = kind.decode(found) ?: return
        loading[kind.nameOf(resource)] = resource
    }

    private suspend fun synced(items: PersistentMap<String, T>, revision: Long) = lock.withLock {
        val current = state.value
        val changes = differences(before = current.items, after = items, revision = revision)
        val isResync = current.revision > 0L
        if (isResync) resynced.incrementAndFetch()
        val oldest = current.oldest.takeIf { isResync } ?: revision
        val history = trimmed(current.history.addingAll(changes), oldest)
        state.value = Snapshot(
            revision = revision,
            items = items,
            history = history.first,
            oldest = history.second,
            isSynced = true,
        )
        changes.forEach(::fannedOut)
    }

    private suspend fun applied(change: Change.Mutation<T>) = lock.withLock {
        val current = state.value
        val items = when (change) {
            is Change.Put -> current.items.putting(kind.nameOf(change.resource), change.resource)
            is Change.Deleted -> current.items.removing(change.name)
        }
        val history = trimmed(current.history.adding(change), current.oldest)
        state.value = current.changed(
            revision = change.revision,
            items = items,
            history = history.first,
            oldest = history.second,
        )
        fannedOut(change)
    }

    private suspend fun progressed(revision: Long) = lock.withLock {
        val current = state.value
        state.value = current.changed(revision = maxOf(a = revision, b = current.revision))
    }

    private fun differences(before: Map<String, T>, after: Map<String, T>, revision: Long): List<Change<T>> {
        val removed = before.keys.filter { name -> name !in after }.map { name -> Change.Deleted(revision, name) }
        val changed = after.filter { (name, resource) -> before[name] != resource }.values
        return removed + changed.map { resource -> Change.Put(revision = revision, resource = resource) }
    }

    private fun trimmed(history: PersistentList<Change<T>>, oldest: Long): Pair<PersistentList<Change<T>>, Long> {
        val excess = history.size - limits.maxHistory
        if (excess <= 0) return history to oldest
        val kept = history.subList(fromIndex = excess, toIndex = history.size).toPersistentList()
        return kept to history[excess - 1].revision
    }

    private fun joined(subscriber: Subscriber<T>, after: Long?): List<Change<T>>? {
        val current = state.value
        val start = after ?: current.revision
        val isKnown = current.isSynced && start >= current.oldest && subscribers.size < limits.maxSubscribers
        if (!isKnown) return null
        subscribers += subscriber
        watching.store(subscribers.size)
        return current.history.filter { change -> change.revision > start }
    }

    private fun fannedOut(change: Change<T>) {
        val lagging = subscribers.filterNot { subscriber -> subscriber.offer(change) }
        lagging.forEach { subscriber ->
            left(subscriber)
            evicted.incrementAndFetch()
            subscriber.evict()
        }
    }

    private fun left(subscriber: Subscriber<T>) {
        subscribers -= subscriber
        watching.store(subscribers.size)
    }

    private companion object {
        private const val EXPIRED: Long = 0L
    }
}
