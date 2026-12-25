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

@file:OptIn(ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class)

package com.davils.kortex.controlplane.internal.cache

import com.davils.kore.core.failure.attempted
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.Stored
import com.davils.kortex.controlplane.internal.registry.changeOf
import com.davils.kortex.controlplane.internal.registry.isUnreadable
import com.davils.kvant.core.namespace.Namespace
import com.davils.kvant.sync.MirrorEvent
import com.davils.kvant.sync.mirror
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign

private fun Kind<*>.unreadable(name: String, revision: Long): ControlPlaneEvent =
    ControlPlaneEvent.EntryUnreadable(kind = this.name.value, name = name, revision = revision)

internal class Cache<T>(
    private val namespace: Namespace,
    private val kind: Kind<T>,
    private val limits: CacheLimits = CacheLimits(),
    private val report: (ControlPlaneEvent) -> Unit = {},
) {
    private val lock: Mutex = Mutex()
    private val state: MutableStateFlow<Snapshot<T>> = MutableStateFlow(Snapshot.empty())
    private val subscribers: MutableSet<Subscriber<T>> = linkedSetOf()
    private val nudges: Channel<Unit> = Channel(Channel.CONFLATED)
    private val rewinds: MutableStateFlow<Head?> = MutableStateFlow(null)
    private val resynced: AtomicInt = AtomicInt(0)
    private val evicted: AtomicInt = AtomicInt(0)
    private val watching: AtomicInt = AtomicInt(0)

    val snapshot: Snapshot<T> get() = state.value

    val isSynced: Boolean get() = state.value.isSynced

    val isOutdated: Boolean get() = state.value.isOutdated

    val resyncs: Int get() = resynced.load()

    val evictions: Int get() = evicted.load()

    val watchers: Int get() = watching.load()

    val isFull: Boolean get() = watchers >= limits.maxSubscribers

    val kindName: String get() = kind.name.value

    fun storedOf(name: String): Stored<T>? {
        val current = state.value
        val resource = current.items[name]?.takeIf { _ -> current.isSynced } ?: return null
        return Stored(resource = resource, lease = current.leases[name])
    }

    suspend fun run(): Nothing = coroutineScope {
        launch { confirm() }
        followAgain()
    }

    private suspend fun followAgain(): Nothing {
        rewinds.collectLatest { head ->
            head?.let { found -> rewound(found) }
            following()
        }
    }

    private suspend fun following(): Nothing {
        while (true) {
            attempted { follow() }
            lock.withLock { state.value = state.value.changed(isLoaded = false) }
            delay(limits.resyncDelay)
        }
    }

    private suspend fun confirm(): Nothing {
        var unconfirmed = 0
        while (true) {
            delay(limits.confirming.interval)
            val confirmed = attempted { withTimeoutOrNull(limits.confirming.patience) { caughtUp() } }
            val isConfirmed = confirmed.getOrNull() == true
            unconfirmed = (unconfirmed + 1).takeUnless { isConfirmed } ?: 0
            if (isConfirmed) lock.withLock { recovered() }
            if (unconfirmed >= limits.confirming.maxMissed) lock.withLock { outdated() }
        }
    }

    private suspend fun caughtUp(): Boolean {
        val before = state.value
        val head = namespace.headOf(kind.prefix)
        if (head.isRewoundFrom(before)) {
            rewinds.value = head
            return false
        }
        nudges.trySend(Unit)
        state.first { found -> found.isLoaded && found.revision >= head.revision }
        return true
    }

    private suspend fun rewound(head: Head) = lock.withLock {
        val from = state.value.revision
        state.value = Snapshot.empty(cluster = head.cluster)
        report(ControlPlaneEvent.CacheRewound(kind = kindName, from = from, revision = head.revision))
        everyoneLeft().forEach { subscriber -> subscriber.evict() }
    }

    private fun everyoneLeft(): List<Subscriber<T>> {
        val gone = subscribers.toList()
        subscribers.clear()
        watching.store(0)
        return gone
    }

    private fun recovered() {
        val current = state.value
        if (!current.isOutdated) return
        state.value = current.changed(isOutdated = false)
        report(ControlPlaneEvent.CacheSynced(kind = kindName, revision = current.revision))
    }

    private fun outdated() {
        val current = state.value
        if (current.isOutdated) return
        state.value = current.changed(isOutdated = true)
        report(ControlPlaneEvent.CacheOutdated(kind = kindName, revision = current.revision))
        everyoneLeft().forEach { subscriber -> subscriber.end() }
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
        val start = after ?: snapshot.revision
        val subscriber = Subscriber<T>(capacity = limits.subscriberBuffer, start = start)
        val replay = lock.withLock { joined(subscriber, start) }
        replay?.let { changes -> followed(subscriber, changes) }
        if (!subscriber.isEnded) emit(Change.Cancelled(revision = EXPIRED))
    }

    private suspend fun FlowCollector<Change<T>>.followed(subscriber: Subscriber<T>, replay: List<Change<T>>) {
        try {
            replay.forEach { change -> emit(change) }
            var isOpen = true
            while (isOpen) {
                val next = select<ChannelResult<Change<T>>?> {
                    subscriber.changes.onReceiveCatching { result -> result }
                    onTimeout(limits.bookmarkInterval) { null }
                }
                val change = next?.getOrNull() ?: bookmarkOf(subscriber).takeIf { next == null }
                change?.let { found -> emit(found) }
                isOpen = next?.isClosed != true
            }
        } finally {
            withContext(NonCancellable) { lock.withLock { left(subscriber) } }
        }
    }

    private suspend fun bookmarkOf(subscriber: Subscriber<T>): Change<T>? = lock.withLock {
        val current = state.value
        val bookmark = Change.Bookmark(revision = current.revision)
        val isCurrent = current.isSynced && !subscriber.isBehind(current.revision)
        bookmark.takeIf { isCurrent && subscriber.changes.isEmpty }
    }

    private suspend fun follow() {
        val before = state.value
        val head = namespace.headOf(kind.prefix)
        if (head.isRewoundFrom(before)) rewound(head)
        val revision = head.revision
        val isFirst = before.cluster == Snapshot.NO_CLUSTER
        val warmStart = maxOf(a = 1L, b = revision - limits.warmRevisions)
        val loading = Loading<T>(head = head, historyFrom = warmStart.takeIf { isFirst } ?: 0L)
        val events = namespace.mirror(kind.prefix) {
            isIsolated = true
            isProgressNotified = true
            maxKeys = limits.maxKeys
            progressRequests = nudges.receiveAsFlow()
            pageSize = kind.pageSize
            this.revision = revision
            historyFrom = loading.historyFrom
        }
        events.collect { event -> on(event, loading) }
    }

    private suspend fun on(event: MirrorEvent, loading: Loading<T>) {
        when (event) {
            is MirrorEvent.Loaded -> loading.load(event.kv, kind)
            is MirrorEvent.History -> loading.history += kind.changeOf(event.event)
            is MirrorEvent.Synced -> synced(loading, event.revision)
            is MirrorEvent.Changed -> changed(event)
            is MirrorEvent.Progress -> progressed(event.revision)
        }
    }

    private suspend fun changed(event: MirrorEvent.Changed) {
        val watched = event.event
        val change = kind.changeOf(watched)
        val isBroken = isUnreadable(watched, change)
        applied(change = change, lease = watched.kv.lease, isBroken = isBroken)
        if (isBroken) report(kind.unreadable(name = kind.resourceOf(watched.kv.key), revision = change.revision))
    }

    private suspend fun warmOf(loading: Loading<T>, revision: Long): History<T> {
        val start = loading.historyFrom
        val isWarm = start > 0L && namespace.isKept(kind.prefix, revision = start + 1L)
        if (!isWarm) return History(oldest = revision)
        return History<T>(oldest = start).adding(loading.history, limits)
    }

    private suspend fun synced(loading: Loading<T>, revision: Long) {
        val warm = warmOf(loading, revision)
        lock.withLock { stored(loading = loading, revision = revision, warm = warm) }
    }

    private fun stored(loading: Loading<T>, revision: Long, warm: History<T>) {
        val items = loading.items.build()
        val current = state.value
        val changes = loading.changesFrom(before = current.items, revision = revision)
        val isResync = current.revision > 0L
        if (isResync) resynced += 1
        val synced = ControlPlaneEvent.CacheSynced(kind = kindName, revision = revision)
        report(ControlPlaneEvent.CacheResynced(kind = kindName, revision = revision).takeIf { isResync } ?: synced)
        val kept = current.history.takeIf { isResync } ?: warm
        state.value = Snapshot(
            revision = revision,
            items = items,
            history = kept.adding(changes, limits),
            isLoaded = true,
            isOutdated = current.isOutdated,
            leases = loading.leases.build(),
            unreadable = loading.unreadable.build(),
            cluster = loading.head.cluster,
        )
        changes.forEach(::fannedOut)
        val broken = loading.unreadable.filter { (name, seen) -> current.unreadable[name] != seen }
        broken.forEach { (name, seen) -> report(kind.unreadable(name = name, revision = seen)) }
    }

    private suspend fun applied(change: Change.Mutation<T>, lease: Long, isBroken: Boolean) = lock.withLock {
        val current = state.value
        val name = when (change) {
            is Change.Put -> kind.nameOf(change.resource)
            is Change.Deleted -> change.name
        }
        val items = when (change) {
            is Change.Put -> current.items.putting(name, change.resource)
            is Change.Deleted -> current.items.removing(name)
        }
        val isLeased = change is Change.Put && lease != NO_LEASE
        val leases = current.leases.putting(name, lease).takeIf { isLeased } ?: current.leases.removing(name)
        val others = current.unreadable.removing(name)
        val unreadable = others.putting(name, change.revision).takeIf { isBroken } ?: others
        state.value = current.changed(
            revision = change.revision,
            items = items,
            history = current.history.adding(listOf(change), limits),
            leases = leases,
            unreadable = unreadable,
        )
        fannedOut(change)
    }

    private suspend fun progressed(revision: Long) = lock.withLock {
        val current = state.value
        state.value = current.changed(revision = maxOf(a = revision, b = current.revision))
    }

    private fun joined(subscriber: Subscriber<T>, start: Long): List<Change<T>>? {
        val current = state.value
        val isKnown = current.isSynced && start >= current.history.oldest && subscribers.size < limits.maxSubscribers
        if (!isKnown) return null
        subscribers += subscriber
        watching.store(subscribers.size)
        return current.history.changes.filter { change -> change.revision > start }
    }

    private fun fannedOut(change: Change<T>) {
        val lagging = subscribers.filterNot { subscriber -> subscriber.offer(change) }
        lagging.forEach { subscriber ->
            left(subscriber)
            evicted += 1
            report(ControlPlaneEvent.WatcherEvicted(kindName))
            subscriber.evict()
        }
    }

    private fun left(subscriber: Subscriber<T>) {
        subscribers -= subscriber
        watching.store(subscribers.size)
    }

    private companion object {
        private const val EXPIRED: Long = 0L
        private const val NO_LEASE: Long = 0L
    }
}
