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
     * What happens to the watch cache of a kind.
     *
     * @since 1.0.0
     */
    public sealed interface OfCache : ControlPlaneEvent {
        /**
         * The name of the kind, such as `instances`.
         *
         * @since 1.0.0
         */
        public val kind: String
    }

    /**
     * The watch cache of a kind holds what etcd held at [revision] for the first time, or again after
     * [CacheOutdated] or [CacheRewound], and serves from now on.
     *
     * @property kind the name of the kind, such as `instances`.
     * @property revision the revision of etcd the cache reached.
     * @since 1.0.0
     */
    public class CacheSynced internal constructor(override val kind: String, public val revision: Long) :
        OfCache {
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
    public class CacheResynced internal constructor(override val kind: String, public val revision: Long) :
        OfCache {
        override fun toString(): String = "CacheResynced($kind@$revision)"
    }

    /**
     * An entry of a kind in etcd is no resource of it, such as after a write past the control plane or by a newer
     * version. Every instance of the control plane treats it as missing until it is written again or deleted.
     *
     * @property kind the name of the kind.
     * @property name the name of the entry.
     * @property revision the revision of etcd that wrote the entry.
     * @since 1.0.0
     */
    public class EntryUnreadable internal constructor(
        override val kind: String,
        public val name: String,
        public val revision: Long,
    ) : OfCache {
        override fun toString(): String = "EntryUnreadable($kind/$name@$revision)"
    }

    /**
     * A service has more ready instances than its endpoint slices take, so that some of them get no calls. Reported
     * once until all of them fit again; the meter `kortex.controlplane.endpoints.omitted` follows their number.
     *
     * @property service the name of the service.
     * @property count how many instances did not fit when it was seen first.
     * @since 1.0.0
     */
    public class EndpointsOmitted internal constructor(public val service: String, public val count: Int) :
        ControlPlaneEvent {
        override fun toString(): String = "EndpointsOmitted($service, count=$count)"
    }

    /**
     * This instance of the control plane could not confirm with etcd that the cache of a kind is current, such as
     * because it lost the connection. It ends the watches of the kind, takes no new ones and is not ready until etcd
     * confirms the cache again, which is reported as [CacheSynced].
     *
     * @property kind the name of the kind.
     * @property revision the revision of etcd the cache saw last, zero when it never synced.
     * @since 1.0.0
     */
    public class CacheOutdated internal constructor(override val kind: String, public val revision: Long) :
        OfCache {
        override fun toString(): String = "CacheOutdated($kind@$revision)"
    }

    /**
     * Etcd answered with a smaller revision than the cache of a kind has seen or as another cluster, such as after a
     * restore from a backup. The cache forgets what it held, cancels every watch of the kind and is not ready until it
     * read etcd again, which is reported as [CacheSynced].
     *
     * @property kind the name of the kind.
     * @property from the revision the cache had seen.
     * @property revision the revision etcd went back to.
     * @since 1.0.0
     */
    public class CacheRewound internal constructor(
        override val kind: String,
        public val from: Long,
        public val revision: Long,
    ) : OfCache {
        override fun toString(): String = "CacheRewound($kind@$from->$revision)"
    }

    /**
     * A watcher fell behind the changes of a kind and was cancelled, so that it lists again; the others were not held
     * up.
     *
     * @property kind the name of the kind.
     * @since 1.0.0
     */
    public class WatcherEvicted internal constructor(override val kind: String) : OfCache {
        override fun toString(): String = "WatcherEvicted($kind)"
    }

    /**
     * A service registered as many instances as [ControlPlaneBuilder.maxInstances] allows, or the registry holds as
     * many as it can, so a further instance of the service is refused. Reported once until the service registers one
     * again.
     *
     * @property service the name of the service.
     * @property limit how many instances a service may register.
     * @since 1.0.0
     */
    public class InstanceLimitReached internal constructor(public val service: String, public val limit: Int) :
        ControlPlaneEvent {
        override fun toString(): String = "InstanceLimitReached($service, limit=$limit)"
    }

    /**
     * An instance of the control plane refused a watch, since it serves as many as [ControlPlaneBuilder.maxWatches]
     * allows or the service holds its share of them; the agent of that service lists again and again instead. Reported
     * at most once a minute.
     *
     * @property service the SPIFFE id of the service whose watch was refused.
     * @property limit how many watches the instance serves.
     * @since 1.0.0
     */
    public class WatchLimitReached internal constructor(public val service: String, public val limit: Int) :
        ControlPlaneEvent {
        override fun toString(): String = "WatchLimitReached($service, limit=$limit)"
    }

    /**
     * The ready instances of the cell fell by more than the panic threshold within the time to live of an instance, at
     * least a minute; the endpoint controller removes no endpoint until the panic ends. A new leader measures the
     * loss from the endpoints it finds in the slices of its cell.
     *
     * @property ready the ready instances now.
     * @property previous the most ready instances in that time.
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
     * An instance did not apply a config, such as one whose patch does not fit the section, and goes on with what it
     * had. Reported once for every version of a config by every instance of the control plane that hears of it.
     *
     * @property config the name of the config.
     * @property service the name of the service the config is for.
     * @property instance the first instance that refused it.
     * @since 1.0.0
     */
    public class ConfigRefused internal constructor(
        public val config: String,
        public val service: String,
        public val instance: String,
    ) : ControlPlaneEvent {
        override fun toString(): String = "ConfigRefused($config, $service/$instance)"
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
     * This instance of the control plane can neither lead nor wait for the leadership, such as when its user may not
     * write to etcd; it tries again until it can. Reported once per reason, until etcd lets it take part again.
     *
     * @property code the error etcd named, such as `PERMISSION_DENIED`, or a constant description of the failure.
     * @since 1.0.0
     */
    public class LeadershipFailed internal constructor(public val code: String) : ControlPlaneEvent {
        override fun toString(): String = "LeadershipFailed($code)"
    }

    /**
     * A piece of the work of the leader failed; it is tried again with the next beat and holds up no other piece.
     * Reported once, until the piece succeeds again.
     *
     * @property work the name of the work, such as `rollouts`.
     * @property subject the name of the resource, the service or the cell that failed, or `null` when the work failed
     *   as a whole.
     * @since 1.0.0
     */
    public class LeaderWorkFailed internal constructor(public val work: String, public val subject: String?) :
        ControlPlaneEvent {
        override fun toString(): String = "LeaderWorkFailed(${listOfNotNull(work, subject).joinToString()})"
    }

    /**
     * The control plane does not take the trust bundle a peered cell offers, or gets none. The bundle it holds stays
     * as long as it is valid. Reported once per reason, by the leader.
     *
     * @property cell the cell.
     * @property reason why the bundle is not taken.
     * @since 1.0.0
     */
    public class TrustBundleRefused internal constructor(
        public val cell: String,
        public val reason: TrustBundleRefusal,
    ) : ControlPlaneEvent {
        override fun toString(): String = "TrustBundleRefused($cell, $reason)"
    }

    /**
     * A peered cell offers more endpoint slices of the imported services than this cell takes from it, or some that
     * cannot be used. What was imported before and is still offered stays. Reported once, until the offer fits again.
     *
     * @property cell the cell.
     * @since 1.0.0
     */
    public class PeerImportLimited internal constructor(public val cell: String) : ControlPlaneEvent {
        override fun toString(): String = "PeerImportLimited($cell)"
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
