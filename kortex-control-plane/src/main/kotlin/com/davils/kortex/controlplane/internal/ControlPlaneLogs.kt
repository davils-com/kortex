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
package com.davils.kortex.controlplane.internal

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.log
import com.davils.kore.kheck.warn
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition

private const val KIND: String = "kind"
private const val REWOUND_FROM: String = "from"
private const val REVISION: String = "revision"
private const val READY: String = "ready"
private const val PREVIOUS: String = "previous"
private const val ROLLOUT: String = "rollout"
private const val CONFIG: String = "config"
private const val FLEET: String = "fleet"
private const val CONDITION: String = "condition"
private const val INSTANCE: String = "instance"
private const val SERVICE: String = "service"
private const val BY: String = "by"
private const val PHASE: String = "phase"
private const val CELL: String = "cell"
private const val REASON: String = "reason"
private const val NAME: String = "name"
private const val COUNT: String = "count"
private const val CODE: String = "code"
private const val WORK: String = "work"
private const val SUBJECT: String = "subject"
private const val LIMIT: String = "limit"

internal fun Logger.log(event: ControlPlaneEvent) {
    when (event) {
        is ControlPlaneEvent.OfCache -> logCache(event)
        is ControlPlaneEvent.InstanceLimitReached -> logLimit(event)
        is ControlPlaneEvent.WatchLimitReached -> logWatches(event)
        is ControlPlaneEvent.EndpointsOmitted -> logEndpointsOmitted(event)
        is ControlPlaneEvent.PanicEntered -> logPanicEntered(event)
        ControlPlaneEvent.PanicExited -> logPanicExited()
        is ControlPlaneEvent.FleetTransitioned -> logFleetTransitioned(event)
        is ControlPlaneEvent.DrainOrdered -> logDrainOrdered(event)
        is ControlPlaneEvent.RolloutTransitioned -> logRolloutTransitioned(event)
        is ControlPlaneEvent.StagingTransitioned -> logStagingTransitioned(event)
        is ControlPlaneEvent.PeerConnected -> logPeerConnected(event)
        is ControlPlaneEvent.PeerLost -> logPeerLost(event)
        is ControlPlaneEvent.TrustBundleRefused -> logTrustBundleRefused(event)
        is ControlPlaneEvent.PeerImportLimited -> logPeerImportLimited(event)
        is ControlPlaneEvent.LeadershipFailed -> logLeadershipFailed(event)
        is ControlPlaneEvent.LeaderWorkFailed -> logLeaderWorkFailed(event)
    }
}

private fun Logger.logCache(event: ControlPlaneEvent.OfCache) {
    when (event) {
        is ControlPlaneEvent.CacheSynced -> logCacheSynced(event)
        is ControlPlaneEvent.CacheResynced -> logCacheResynced(event)
        is ControlPlaneEvent.CacheOutdated -> logOutdated(event)
        is ControlPlaneEvent.CacheRewound -> logRewound(event)
        is ControlPlaneEvent.EntryUnreadable -> logEntryUnreadable(event)
        is ControlPlaneEvent.WatcherEvicted -> logWatcherEvicted(event)
    }
}

private fun Logger.logCacheSynced(event: ControlPlaneEvent.CacheSynced) {
    info {
        field(name = KIND, value = event.kind)
        field(name = REVISION, value = event.revision.toString())
        "The watch cache of a kind synced"
    }
}

private fun Logger.logCacheResynced(event: ControlPlaneEvent.CacheResynced) {
    warn {
        field(name = KIND, value = event.kind)
        field(name = REVISION, value = event.revision.toString())
        "The watch cache of a kind read etcd again"
    }
}

private fun Logger.logEntryUnreadable(event: ControlPlaneEvent.EntryUnreadable) {
    log(level = LogLevel.Error) {
        field(name = KIND, value = event.kind)
        field(name = NAME, value = event.name)
        field(name = REVISION, value = event.revision.toString())
        "An entry of the registry cannot be read"
    }
}

private fun Logger.logEndpointsOmitted(event: ControlPlaneEvent.EndpointsOmitted) {
    log(level = LogLevel.Error) {
        field(name = SERVICE, value = event.service)
        field(name = COUNT, value = event.count.toString())
        "A service has more ready instances than its endpoint slices take"
    }
}

private fun Logger.logWatcherEvicted(event: ControlPlaneEvent.WatcherEvicted) {
    warn {
        field(name = KIND, value = event.kind)
        "A watcher fell behind and was cancelled"
    }
}

private fun Logger.logPanicEntered(event: ControlPlaneEvent.PanicEntered) {
    warn {
        field(name = READY, value = event.ready.toString())
        field(name = PREVIOUS, value = event.previous.toString())
        "The endpoint controller holds every removal in a panic"
    }
}

private fun Logger.logPanicExited() {
    info {
        "The panic of the endpoint controller ended"
    }
}

private fun Logger.logPeerConnected(event: ControlPlaneEvent.PeerConnected) {
    info {
        field(name = CELL, value = event.cell)
        "The control plane of a peered cell answers"
    }
}

private fun Logger.logPeerLost(event: ControlPlaneEvent.PeerLost) {
    warn {
        field(name = CELL, value = event.cell)
        "The control plane of a peered cell stopped answering"
    }
}

private fun Logger.logFleetTransitioned(event: ControlPlaneEvent.FleetTransitioned) {
    log(level = levelOf(event.condition)) {
        field(name = FLEET, value = event.fleet)
        field(name = CONDITION, value = event.condition.value)
        "A fleet entered another condition"
    }
}

private fun Logger.logDrainOrdered(event: ControlPlaneEvent.DrainOrdered) {
    info {
        field(name = INSTANCE, value = event.instance)
        field(name = SERVICE, value = event.service)
        field(name = BY, value = event.by)
        "An instance was ordered to stop in an orderly way"
    }
}

private fun Logger.logRolloutTransitioned(event: ControlPlaneEvent.RolloutTransitioned) {
    info {
        field(name = ROLLOUT, value = event.rollout)
        field(name = PHASE, value = event.phase.toString())
        "A rollout moved to another phase"
    }
}

private fun Logger.logStagingTransitioned(event: ControlPlaneEvent.StagingTransitioned) {
    info {
        field(name = CONFIG, value = event.config)
        field(name = PHASE, value = event.phase.toString())
        "A staged config moved to another phase"
    }
}

private fun Logger.logTrustBundleRefused(event: ControlPlaneEvent.TrustBundleRefused) {
    warn {
        field(name = CELL, value = event.cell)
        field(name = REASON, value = event.reason.toString())
        "The trust bundle of a peered cell is not taken"
    }
}

private fun Logger.logPeerImportLimited(event: ControlPlaneEvent.PeerImportLimited) {
    warn {
        field(name = CELL, value = event.cell)
        "A peered cell offers endpoint slices this cell does not take"
    }
}

private fun Logger.logLeadershipFailed(event: ControlPlaneEvent.LeadershipFailed) {
    log(level = LogLevel.Error) {
        field(name = CODE, value = event.code)
        "The control plane cannot take part in the leadership"
    }
}

private fun Logger.logLeaderWorkFailed(event: ControlPlaneEvent.LeaderWorkFailed) {
    log(level = LogLevel.Error) {
        field(name = WORK, value = event.work)
        event.subject?.let { subject -> field(name = SUBJECT, value = subject) }
        "A piece of the work of the leader failed"
    }
}

private fun levelOf(condition: ControlPlaneFleetCondition): LogLevel =
    LogLevel.Info.takeIf { condition == ControlPlaneFleetCondition.MET }
        ?: LogLevel.Error.takeIf { condition == ControlPlaneFleetCondition.UNAVAILABLE }
        ?: LogLevel.Warn

private fun Logger.logWatches(event: ControlPlaneEvent.WatchLimitReached) {
    warn {
        field(name = SERVICE, value = event.service)
        field(name = LIMIT, value = event.limit.toString())
        "No further watch of a service is served, raise the limit of the watches or run more control planes"
    }
}

private fun Logger.logLimit(event: ControlPlaneEvent.InstanceLimitReached) {
    warn {
        field(name = SERVICE, value = event.service)
        field(name = LIMIT, value = event.limit.toString())
        "A service registered as many instances as it may, no further one is taken"
    }
}

private fun Logger.logOutdated(event: ControlPlaneEvent.CacheOutdated) {
    warn {
        field(name = KIND, value = event.kind)
        field(name = REVISION, value = event.revision.toString())
        "Etcd does not confirm the watch cache of a kind, its watches end"
    }
}

private fun Logger.logRewound(event: ControlPlaneEvent.CacheRewound) {
    log(level = LogLevel.Error) {
        field(name = KIND, value = event.kind)
        field(name = REWOUND_FROM, value = event.from.toString())
        field(name = REVISION, value = event.revision.toString())
        "Etcd went back to an older revision or is another cluster, the watch cache of a kind starts over"
    }
}

internal fun reportOf(events: EventBus, logger: Logger): (ControlPlaneEvent) -> Unit {
    val emitter = Emitter(events, ControlPlaneEvent.TOPIC)
    return { event -> if (!emitter.send(event)) logger.log(event) }
}
