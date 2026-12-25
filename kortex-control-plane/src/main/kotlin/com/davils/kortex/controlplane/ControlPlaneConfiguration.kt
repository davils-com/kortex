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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.controlplane.internal.areMembers
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import kotlin.time.Duration

/**
 * How the addon [ControlPlane] keeps the registry of a mesh, as [ControlPlaneBuilder] describes it.
 *
 * Immutable.
 *
 * @property trustDomain the trust domain whose services the control plane serves.
 * @property admins the SPIFFE ids that may do everything, without a role binding.
 * @property instanceTtl how long an instance lives without a heartbeat unless it names another time.
 * @property leadership how long the leadership of the endpoint controller outlives a leader that stopped answering.
 * @property cell the cell this control plane governs.
 * @property region the region of the cell.
 * @property zones the zones of the cell; empty when any zone is taken.
 * @property federationRoots the offline roots the trust bundles of other cells must chain to.
 * @property crypto the primitives that validate those bundles, or `null`.
 * @param limits how much one service and the whole control plane may hold.
 * @since 1.0.0
 */
public class ControlPlaneConfiguration internal constructor(
    public val trustDomain: TrustDomain?,
    public val admins: Set<String>,
    public val instanceTtl: Duration,
    public val leadership: Duration,
    public val cell: String,
    public val region: String,
    public val zones: Set<String>,
    public val federationRoots: List<Certificate> = emptyList(),
    public val crypto: Crypto? = null,
    limits: Limits = Limits(),
) : Validatable {
    /**
     * How many instances one service may register.
     *
     * @since 1.0.0
     */
    public val maxInstances: Int = limits.maxInstances

    /**
     * How many watches an instance of the control plane serves at once.
     *
     * @since 1.0.0
     */
    public val maxWatches: Int = limits.maxWatches

    internal class Limits(
        val maxInstances: Int = ControlPlaneBuilder.DEFAULT_MAX_INSTANCES,
        val maxWatches: Int = ControlPlaneBuilder.DEFAULT_MAX_WATCHES,
    )

    override fun ValidationScope.validate() {
        if (trustDomain == null) fail(::trustDomain, "must name a valid trust domain", ViolationCodes.INVALID)
        val areIdentified = areMembers(ids = admins, domain = trustDomain)
        if (!areIdentified) fail(::admins, "must be SPIFFE ids of the trust domain", ViolationCodes.INVALID)
        val isTtlFitting = instanceTtl in ControlPlaneBuilder.MIN_INSTANCE_TTL..ControlPlaneBuilder.MAX_INSTANCE_TTL
        if (!isTtlFitting) fail(::instanceTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLeadershipFitting = leadership in ControlPlaneBuilder.MIN_LEADERSHIP..ControlPlaneBuilder.MAX_LEADERSHIP
        if (!isLeadershipFitting) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
        validateLimits()
        if (!isLabel(cell)) fail(::cell, LABEL, ViolationCodes.INVALID)
        if (!isLabel(region)) fail(::region, LABEL, ViolationCodes.INVALID)
        if (federationRoots.size > ControlPlaneBuilder.MAX_FEDERATION_ROOTS) {
            fail(::federationRoots, "must be at most eight certificates", ViolationCodes.OUT_OF_RANGE)
        }
        if (federationRoots.isNotEmpty() && crypto == null) {
            fail(::crypto, "must be set to validate the trust bundles of other cells", ViolationCodes.INVALID)
        }
        val areZonesFitting = zones.size <= MAX_ZONES && zones.all(::isLabel)
        if (!areZonesFitting) {
            fail(
                ::zones,
                "must be at most 64 labels of the domain name system",
                ViolationCodes.INVALID,
            )
        }
    }

    private fun ValidationScope.validateLimits() {
        val isQuotaFitting = maxInstances in 1..ControlPlaneBuilder.MAX_INSTANCES
        if (!isQuotaFitting) fail(::maxInstances, RANGE, ViolationCodes.OUT_OF_RANGE)
        val areWatchesFitting = maxWatches in 1..ControlPlaneBuilder.MAX_WATCHES
        if (!areWatchesFitting) fail(::maxWatches, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    internal fun trustDomainOrThrow(): TrustDomain = checkNotNull(
        trustDomain,
    ) { "Only a valid description is handed out" }

    override fun toString(): String = "ControlPlaneConfiguration(${trustDomain?.name.orEmpty()}, admins=${admins.size})"

    private companion object {
        private const val RANGE: String = "is out of its range"
        private const val LABEL: String = "must be a label of the domain name system"
    }
}
