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
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.configuration.DurationText
import com.davils.kortex.configuration.isTrustDomain
import com.davils.krypt.spiffe.SpiffeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val RANGE: String = "must lie within the range of the control plane"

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
 * @property instanceTtl how long an instance stays registered without a heartbeat.
 * @property leadership the term of the lead of the endpoint controller.
 * @param adminIds the SPIFFE ids that may do everything, written as `admins`.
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
) : Validatable {
    /**
     * The SPIFFE ids that may do everything without a role binding.
     *
     * @since 1.0.0
     */
    @Transient
    public val admins: List<String> = adminIds.immutableList()

    private val facts: List<Any?> get() = listOf(trustDomain, instanceTtl, leadership, adminIds)

    /**
     * Requires a trust domain, ids of SPIFFE and durations within the ranges of [ControlPlaneBuilder].
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isTrustDomain(trustDomain)) fail(::trustDomain, "must be a trust domain", ViolationCodes.INVALID)
        val isIdentified = admins.all { id -> SpiffeId.parse(id) is Outcome.Success }
        if (!isIdentified) fail(::admins, "must be SPIFFE ids", ViolationCodes.INVALID)
        val isLiving = instanceTtl in ControlPlaneBuilder.MIN_INSTANCE_TTL..ControlPlaneBuilder.MAX_INSTANCE_TTL
        if (!isLiving) fail(::instanceTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLeading = leadership in ControlPlaneBuilder.MIN_LEADERSHIP..ControlPlaneBuilder.MAX_LEADERSHIP
        if (!isLeading) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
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
            "leadership=$leadership, admins=${admins.size})"
}
