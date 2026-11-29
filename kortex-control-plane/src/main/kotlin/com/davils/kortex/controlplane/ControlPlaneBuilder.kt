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
import com.davils.krypt.spiffe.TrustDomain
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
     * How long the leadership of the endpoint controller outlives a leader that stopped answering, between
     * [MIN_LEADERSHIP] and [MAX_LEADERSHIP]; [DEFAULT_LEADERSHIP] by default.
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
    )

    /**
     * The defaults and limits of the control plane.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How long an instance lives without a heartbeat unless another time is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INSTANCE_TTL: Duration = 10.seconds

        /**
         * The shortest time an instance lives without a heartbeat.
         *
         * @since 1.0.0
         */
        public val MIN_INSTANCE_TTL: Duration = 1.seconds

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
        public val MIN_LEADERSHIP: Duration = 1.seconds

        /**
         * The longest leadership of the endpoint controller.
         *
         * @since 1.0.0
         */
        public val MAX_LEADERSHIP: Duration = 1.minutes
    }
}
