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

package com.davils.kortex.agent

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.krypt.core.algorithm.KeyType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val RANGE: String = "must lie within the range of the agent"

/**
 * The section `agent` of the configuration of a service: how its instance registers with the control plane of the
 * mesh, turned into the configuration of [Agent] by [AgentSection]. The credentials and the discovery stay with the
 * code.
 *
 * ```yaml
 * agent:
 *   host: orders-0.prod.example
 *   hostId: node-7
 *   heartbeat: 3s
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property host the host name or address under which other services reach this instance; required.
 * @property hostId the name of the host this instance runs on, or `null` to keep every call on the mesh.
 * @property zone the zone this instance runs in, or `null` when the mesh has no zones.
 * @property controlPlane the name of the service of the control plane.
 * @property authority the name of the service of the authority.
 * @property heartbeat how often the instance tells the control plane that it lives.
 * @property instanceTtl how long the instance stays registered without a heartbeat.
 * @property bundleRefresh how often the agent reads the authorities the mesh trusts.
 * @property isAccessEnforced whether the access policies guard the mesh listener, written as `enforceAccess`.
 * @property keyType the type of the keys of the certificates of the instance.
 * @since 1.0.0
 */
@Serializable
public class AgentModel(
    public val host: String = "",
    public val hostId: String? = null,
    public val zone: String? = null,
    public val controlPlane: String = AgentBuilder.DEFAULT_CONTROL_PLANE,
    public val authority: String = AgentBuilder.DEFAULT_AUTHORITY,
    @Serializable(with = DurationText::class)
    public val heartbeat: Duration = AgentBuilder.DEFAULT_HEARTBEAT,
    @Serializable(with = DurationText::class)
    public val instanceTtl: Duration = AgentBuilder.DEFAULT_INSTANCE_TTL,
    @Serializable(with = DurationText::class)
    public val bundleRefresh: Duration = AgentBuilder.DEFAULT_BUNDLE_REFRESH,
    @SerialName("enforceAccess")
    public val isAccessEnforced: Boolean = true,
    public val keyType: KeyType = KeyType.P256,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            host,
            hostId,
            zone,
            controlPlane,
            authority,
            heartbeat,
            instanceTtl,
            bundleRefresh,
            isAccessEnforced,
            keyType,
        )

    /**
     * Requires a host, the names of the control plane and the authority, and durations in range.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (host.isBlank()) fail(::host, "must name the host of the instance", ViolationCodes.MISSING)
        val isNamed = controlPlane.isNotBlank() && authority.isNotBlank()
        if (!isNamed) fail(::controlPlane, "must name the control plane and the authority", ViolationCodes.INVALID)
        val isBeating = heartbeat in AgentBuilder.MIN_HEARTBEAT..AgentBuilder.MAX_HEARTBEAT
        if (!isBeating) fail(::heartbeat, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLiving = instanceTtl in AgentBuilder.MIN_INSTANCE_TTL..AgentBuilder.MAX_INSTANCE_TTL
        if (!isLiving) fail(::instanceTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isRefreshing = bundleRefresh in AgentBuilder.MIN_BUNDLE_REFRESH..AgentBuilder.MAX_BUNDLE_REFRESH
        if (!isRefreshing) fail(::bundleRefresh, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AgentModel && facts == other.facts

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
    override fun toString(): String {
        val quotedHost = listOfNotNull(hostId).joinToString { name -> SafeText.quoted(name) }
        val shownHostId = quotedHost.ifEmpty { "none" }
        return "AgentModel(host=${SafeText.quoted(host)}, hostId=$shownHostId, " +
            "controlPlane=${SafeText.quoted(controlPlane)}, " +
            "authority=${SafeText.quoted(authority)}, heartbeat=$heartbeat, instanceTtl=$instanceTtl, " +
            "isAccessEnforced=$isAccessEnforced, keyType=$keyType)"
    }
}
