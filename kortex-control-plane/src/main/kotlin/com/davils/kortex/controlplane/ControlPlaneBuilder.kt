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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the control plane of a mesh: its trust domain, the principals that administer it, how long an instance
 * lives without a heartbeat and how long the leadership of its endpoint controller lasts.
 *
 * ```
 * install(ControlPlane) {
 *     trustDomain = "prod.example"
 *     admin("spiffe://prod.example/service/operator")
 * }
 * ```
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every call throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ControlPlaneBuilder internal constructor() : ValidatingBuilder<ControlPlaneConfiguration>() {
    private val admins: MutableSet<String> = linkedSetOf()
    private val zones: MutableSet<String> = linkedSetOf()

    override val subject: String get() = "control plane"

    /**
     * The name of the trust domain of the mesh, such as `prod.example`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var trustDomain: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long an instance lives without a heartbeat unless it names another time, between [MIN_INSTANCE_TTL] and
     * [MAX_INSTANCE_TTL]; [DEFAULT_INSTANCE_TTL] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var instanceTtl: Duration = DEFAULT_INSTANCE_TTL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many instances one service may register, between 1 and [MAX_INSTANCES]; [DEFAULT_MAX_INSTANCES] by default.
     * The limit keeps one service from filling the registry every other service reads.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxInstances: Int = DEFAULT_MAX_INSTANCES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many watches one instance of the control plane serves at once, between 1 and [MAX_WATCHES];
     * [DEFAULT_MAX_WATCHES] by default. An agent that discovers its peers holds five. One service holds at most half of
     * them, and at most a quarter once half of them are taken; a watch past that is refused with 429 and reported as
     * [ControlPlaneEvent.WatchLimitReached]. Raise the `streams` of the admission of the mesh listener with it, which
     * bounds the watches too.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxWatches: Int = DEFAULT_MAX_WATCHES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the leadership of the endpoint controller outlives a leader that stopped answering, between
     * [MIN_LEADERSHIP] and [MAX_LEADERSHIP]; [DEFAULT_LEADERSHIP] by default.
     *
     * The leader plans the endpoints of every service anew once per third of this time, and those of a single service
     * as soon as one of its instances or its rollout changes. An aborted, rolled back or promoted rollout and a new
     * instance are therefore in the endpoint slices within a third of this time and the time the pass takes.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var leadership: Duration = DEFAULT_LEADERSHIP
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The cell this control plane governs, a label of the domain name system; `default` unless set. It is stamped on
     * every instance and on the origin of every endpoint slice, so that cells of a mesh stay apart.
     *
     * A running mesh takes another cell or region when its control planes restart with it one after the other: the
     * leader writes the slices under the new name, the agents follow with a heartbeat, and the slices of the former
     * cell go two minutes later. Give every control plane of the cell the same name.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var cell: String = DEFAULT_PLACE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The region of the cell, a label of the domain name system; `default` unless set.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var region: String = DEFAULT_PLACE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The offline roots of the federation of this cell: the trust bundle of another cell is accepted only when each of
     * its authorities chains to one of them and is constrained to exactly its trust domain; empty by default, and
     * then this cell federates with no other.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var federationRoots: List<Certificate> = emptyList()
        set(value) {
            checkOpen()
            field = value.toList()
        }

    /**
     * The primitives of krypt that validate the trust bundles of other cells; required with [federationRoots].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crypto: Crypto? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Names the zones of the cell, at most 64; an instance that claims another zone is refused. Without zones, any
     * zone is taken.
     *
     * @param names the zones, labels of the domain name system.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun zone(vararg names: String) {
        checkOpen()
        zones += names
    }

    /**
     * Names SPIFFE ids of the trust domain that may do everything in the control plane, without a role binding, such
     * as an operator that writes the first roles.
     *
     * @param ids the SPIFFE ids.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun admin(vararg ids: String) {
        checkOpen()
        admins += ids
    }

    override fun assemble(): ControlPlaneConfiguration = ControlPlaneConfiguration(
        trustDomain = TrustDomain.parse(trustDomain).getOrNull(),
        admins = admins.toSet(),
        instanceTtl = instanceTtl,
        leadership = leadership,
        cell = cell,
        region = region,
        zones = zones.toSet(),
        federationRoots = federationRoots,
        crypto = crypto,
        limits = ControlPlaneConfiguration.Limits(maxInstances = maxInstances, maxWatches = maxWatches),
    )

    /**
     * The defaults and limits of the control plane.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How many instances one service may register unless another limit is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_INSTANCES: Int = 5_000

        /**
         * The highest limit of the instances of one service, as many as the endpoint slices of a service hold.
         *
         * @since 1.0.0
         */
        public const val MAX_INSTANCES: Int = 16_384

        /**
         * How many watches an instance of the control plane serves at once unless another limit is set, a little less
         * than the streams a listener admits by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_WATCHES: Int = 1_000

        /**
         * The highest limit of the watches, as many as a listener may admit streams.
         *
         * @since 1.0.0
         */
        public const val MAX_WATCHES: Int = 65_536

        /**
         * How long an instance lives without a heartbeat unless another time is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INSTANCE_TTL: Duration = 10.seconds

        /**
         * The most offline roots of a federation.
         *
         * @since 1.0.0
         */
        public const val MAX_FEDERATION_ROOTS: Int = 8

        /**
         * The shortest time an instance lives without a heartbeat.
         *
         * @since 1.0.0
         */
        public val MIN_INSTANCE_TTL: Duration = 2.seconds

        /**
         * The longest time an instance lives without a heartbeat.
         *
         * @since 1.0.0
         */
        public val MAX_INSTANCE_TTL: Duration = 5.minutes

        /**
         * The leadership of the endpoint controller unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEADERSHIP: Duration = 10.seconds

        /**
         * The shortest leadership of the endpoint controller.
         *
         * @since 1.0.0
         */
        public val MIN_LEADERSHIP: Duration = 2.seconds

        /**
         * The longest leadership of the endpoint controller.
         *
         * @since 1.0.0
         */
        public val MAX_LEADERSHIP: Duration = 1.minutes
    }
}
