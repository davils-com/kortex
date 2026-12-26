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

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.controlplane.internal.areMembers
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.isTrustDomain
import com.davils.krypt.spiffe.TrustDomain
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val RANGE: String = "must lie within the range of the control plane"
private const val LABEL: String = "must be labels of the domain name system, at most 64 zones"
private const val ROOTS: String = "must name at most ${ControlPlaneBuilder.MAX_FEDERATION_ROOTS} certificates"

/**
 * The section `control-plane` of the configuration of a service: the trust domain of the mesh, the time to live of
 * its instances, the term of the lead of the endpoint controller and the operators that may do everything, turned
 * into the configuration of [ControlPlane] by [ControlPlaneSection].
 *
 * ```yaml
 * control-plane:
 *   trustDomain: prod.example
 *   instanceTtl: 15s
 *   admins: [spiffe://prod.example/service/operator]
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property trustDomain the trust domain of the mesh, such as `prod.example`; required.
 * @property instanceTtl how long an instance stays registered without a heartbeat unless it names a time of its own,
 *   which the agent always does.
 * @property leadership the term of the lead of the endpoint controller.
 * @param adminIds the SPIFFE ids that may do everything, written as `admins`.
 * @property cell the cell this control plane governs.
 * @property region the region of the cell.
 * @param zoneNames the zones of the cell, written as `zones`.
 * @property federationRoots the names of the certificates of the offline roots of the federation of this cell, read
 *   through the materials; none leaves the cell without a federation.
 * @property maxInstances how many instances one service may register.
 * @property maxWatches how many watches an instance of the control plane serves at once; the `streams` of the admission
 *   of the mesh listener bound them too.
 * @since 1.0.0
 */
@Serializable
public class ControlPlaneModel(
    public val trustDomain: String = "",
    @Serializable(with = DurationText::class)
    public val instanceTtl: Duration = ControlPlaneBuilder.DEFAULT_INSTANCE_TTL,
    @Serializable(with = DurationText::class)
    public val leadership: Duration = ControlPlaneBuilder.DEFAULT_LEADERSHIP,
    @SerialName("admins")
    private val adminIds: List<String> = emptyList(),
    public val cell: String = DEFAULT_PLACE,
    public val region: String = DEFAULT_PLACE,
    @SerialName("zones")
    private val zoneNames: List<String> = emptyList(),
    public val federationRoots: List<String> = emptyList(),
    public val maxInstances: Int = ControlPlaneBuilder.DEFAULT_MAX_INSTANCES,
    public val maxWatches: Int = ControlPlaneBuilder.DEFAULT_MAX_WATCHES,
) : Validatable {
    /**
     * The zones of the cell; empty when any zone is taken.
     *
     * @since 1.0.0
     */
    @Transient
    public val zones: List<String> = zoneNames.immutableList()

    /**
     * The SPIFFE ids that may do everything without a role binding.
     *
     * @since 1.0.0
     */
    @Transient
    public val admins: List<String> = adminIds.immutableList()

    private val facts: List<Any?> get() = listOf(
        trustDomain,
        instanceTtl,
        leadership,
        adminIds,
        cell,
        region,
        zoneNames,
        federationRoots,
        maxInstances,
        maxWatches,
    )

    /**
     * Requires a trust domain, ids of SPIFFE within it and durations within the ranges of [ControlPlaneBuilder].
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isTrustDomain(trustDomain)) fail(::trustDomain, "must be a trust domain", ViolationCodes.INVALID)
        val isIdentified = areMembers(ids = admins, domain = TrustDomain.parse(trustDomain).getOrNull())
        if (!isIdentified) fail(::admins, "must be SPIFFE ids of the trust domain", ViolationCodes.INVALID)
        val isLiving = instanceTtl in ControlPlaneBuilder.MIN_INSTANCE_TTL..ControlPlaneBuilder.MAX_INSTANCE_TTL
        if (!isLiving) fail(::instanceTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLeading = leadership in ControlPlaneBuilder.MIN_LEADERSHIP..ControlPlaneBuilder.MAX_LEADERSHIP
        if (!isLeading) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (!isLabel(cell)) fail(::cell, LABEL, ViolationCodes.INVALID)
        if (!isLabel(region)) fail(::region, LABEL, ViolationCodes.INVALID)
        val areZonesFitting = zones.size <= MAX_ZONES && zones.all(::isLabel)
        if (!areZonesFitting) fail(::zones, LABEL, ViolationCodes.INVALID)
        val isRooted = federationRoots.size <= ControlPlaneBuilder.MAX_FEDERATION_ROOTS
        if (!isRooted) fail(::federationRoots, ROOTS, ViolationCodes.OUT_OF_RANGE)
        val isQuotaFitting = maxInstances in 1..ControlPlaneBuilder.MAX_INSTANCES
        if (!isQuotaFitting) fail(::maxInstances, RANGE, ViolationCodes.OUT_OF_RANGE)
        val areWatchesFitting = maxWatches in 1..ControlPlaneBuilder.MAX_WATCHES
        if (!areWatchesFitting) fail(::maxWatches, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ControlPlaneModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ControlPlaneModel(trustDomain=${SafeText.quoted(trustDomain)}, instanceTtl=$instanceTtl, " +
            "leadership=$leadership, admins=${admins.size}, cell=${SafeText.quoted(cell)}, " +
            "region=${SafeText.quoted(region)}, zones=${zones.size}, federationRoots=${federationRoots.size})"
}
