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
package com.davils.kortex.controlplane

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase

/**
 * What happens in the control plane, published by [ControlPlane] on [TOPIC] of the event bus of the service, on
 * transitions only and never per call. An event names kinds, resources, cells and counts, never a value of a
 * resource.
 *
 * @since 1.0.0
 */
public sealed interface ControlPlaneEvent : Event {
    /**
     * The watch cache of a kind holds what etcd held at [revision] for the first time and serves from now on.
     *
     * @property kind the name of the kind, such as `instances`.
     * @property revision the revision of etcd the cache reached.
     * @since 1.0.0
     */
    public class CacheSynced internal constructor(public val kind: String, public val revision: Long) :
        ControlPlaneEvent {
        override fun toString(): String = "CacheSynced($kind@$revision)"
    }

    /**
     * The watch cache of a kind read etcd again, because the history its watch needed was compacted or its watch
     * broke, and sent the difference to its watchers.
     *
     * @property kind the name of the kind.
     * @property revision the revision of etcd the cache reached again.
     * @since 1.0.0
     */
    public class CacheResynced internal constructor(public val kind: String, public val revision: Long) :
        ControlPlaneEvent {
        override fun toString(): String = "CacheResynced($kind@$revision)"
    }

    /**
     * A watcher fell behind the changes of a kind and was cancelled, so that it lists again; the others were not held
     * up.
     *
     * @property kind the name of the kind.
     * @since 1.0.0
     */
    public class WatcherEvicted internal constructor(public val kind: String) : ControlPlaneEvent {
        override fun toString(): String = "WatcherEvicted($kind)"
    }

    /**
     * The ready instances of the cell fell by more than the panic threshold within one pass; the endpoint controller
     * removes no endpoint until the panic ends.
     *
     * @property ready the ready instances now.
     * @property previous the ready instances of the pass before.
     * @since 1.0.0
     */
    public class PanicEntered internal constructor(public val ready: Int, public val previous: Int) :
        ControlPlaneEvent {
        override fun toString(): String = "PanicEntered(ready=$ready, previous=$previous)"
    }

    /**
     * The panic of the endpoint controller ended; it removes lost endpoints again, a share at a time.
     *
     * @since 1.0.0
     */
    public object PanicExited : ControlPlaneEvent {
        override fun toString(): String = "PanicExited"
    }

    /**
     * A fleet entered another condition, such as degraded once an instance was lost.
     *
     * @property fleet the name of the fleet, which is that of its service.
     * @property condition the condition it entered.
     * @since 1.0.0
     */
    public class FleetTransitioned internal constructor(
        public val fleet: String,
        public val condition: ControlPlaneFleetCondition,
    ) : ControlPlaneEvent {
        override fun toString(): String = "FleetTransitioned($fleet, $condition)"
    }

    /**
     * An instance was ordered to stop in an orderly way; it learns of it with its next heartbeat.
     *
     * @property instance the name of the instance.
     * @property service the name of its service.
     * @property by the SPIFFE id that gave the order.
     * @since 1.0.0
     */
    public class DrainOrdered internal constructor(
        public val instance: String,
        public val service: String,
        public val by: String,
    ) : ControlPlaneEvent {
        override fun toString(): String = "DrainOrdered($instance, $service, by=$by)"
    }

    /**
     * A rollout moved to another phase, such as from progressing to rolled back.
     *
     * @property rollout the name of the rollout.
     * @property phase the phase it moved to.
     * @since 1.0.0
     */
    public class RolloutTransitioned internal constructor(
        public val rollout: String,
        public val phase: ControlPlaneRolloutPhase,
    ) : ControlPlaneEvent {
        override fun toString(): String = "RolloutTransitioned($rollout, $phase)"
    }

    /**
     * A staged config moved to another phase, such as from progressing to rolled back.
     *
     * @property config the name of the config.
     * @property phase the phase it moved to.
     * @since 1.0.0
     */
    public class StagingTransitioned internal constructor(
        public val config: String,
        public val phase: ControlPlaneStagingStatusPhase,
    ) : ControlPlaneEvent {
        override fun toString(): String = "StagingTransitioned($config, $phase)"
    }

    /**
     * The control plane of a peered cell answers again, or for the first time.
     *
     * @property cell the name of the peered cell.
     * @since 1.0.0
     */
    public class PeerConnected internal constructor(public val cell: String) : ControlPlaneEvent {
        override fun toString(): String = "PeerConnected($cell)"
    }

    /**
     * The control plane of a peered cell stopped answering; its imports age until they are dropped.
     *
     * @property cell the name of the peered cell.
     * @since 1.0.0
     */
    public class PeerLost internal constructor(public val cell: String) : ControlPlaneEvent {
        override fun toString(): String = "PeerLost($cell)"
    }

    /**
     * The topic of the events.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The topic the control plane publishes on.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ControlPlaneEvent> = TopicKey("kortex.controlplane")
    }
}
