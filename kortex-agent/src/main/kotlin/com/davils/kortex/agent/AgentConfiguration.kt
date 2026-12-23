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

package com.davils.kortex.agent

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.agent.internal.Material
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import kotlin.time.Duration

private val serviceNames: Regex = Regex("[a-z0-9]([-a-z0-9]{0,61}[a-z0-9])?")

private const val MAX_NAME_LENGTH: Int = 253

/**
 * The validated description of the [Agent] of a service.
 *
 * @param crypto the primitives of krypt the agent makes the keys of renewed certificates with.
 * @param credentials the credentials of the service, which the agent renews.
 * @property discovery the discovery the agent fills, or null when it watches no endpoint slices.
 * @property host the host under which the mesh listener of this instance is reached.
 * @property hostId the name of the host of this instance, or null to keep every call on the mesh.
 * @property zone the zone of this instance, or null when the mesh has no zones.
 * @property controlPlane the target of the clients that reaches the control plane.
 * @property authority the target of the clients that reaches the authority.
 * @property heartbeat the interval of the heartbeats and the pause before a list after a watch ended.
 * @property instanceTtl how long the control plane keeps the instance after its last heartbeat.
 * @property bundleRefresh how often the agent reads the authorities the mesh trusts.
 * @property settle how long the instance keeps serving after it left the endpoints on shutdown.
 * @property isAccessEnforced whether the mesh listener lets only the callers through the access policies allow.
 * @property keyType the type of the key of every renewed certificate.
 * @property recovery how the service enrolls again once renewing is no longer possible, or `null`.
 * @since 1.0.0
 */
public class AgentConfiguration internal constructor(
    internal val crypto: Crypto?,
    internal val credentials: MeshCredentials?,
    public val discovery: MeshDiscovery?,
    public val host: String,
    public val hostId: String?,
    public val zone: String?,
    public val controlPlane: String,
    public val authority: String,
    public val heartbeat: Duration,
    public val instanceTtl: Duration,
    public val bundleRefresh: Duration,
    public val settle: Duration,
    public val isAccessEnforced: Boolean,
    public val keyType: KeyType,
    public val recovery: (suspend () -> Outcome<Enrolled, EnrollmentFailure>)? = null,
) : Validatable {
    override fun ValidationScope.validate() {
        if (crypto == null) fail(::crypto, "must name the primitives of krypt", ViolationCodes.MISSING)
        if (credentials == null) fail(::credentials, "must name the credentials of the service", ViolationCodes.MISSING)
        if (host.isBlank() || host.length > MAX_NAME_LENGTH) fail(::host, HOST_MESSAGE, ViolationCodes.MISSING)
        val isHostIdFitting = hostId == null || hostId.length in 1..MAX_NAME_LENGTH
        if (!isHostIdFitting) fail(::hostId, "must be null or a name of at most 253 characters", ViolationCodes.INVALID)
        val isZoneFitting = zone == null || serviceNames.matches(zone)
        if (!isZoneFitting) fail(::zone, "must be null or a label of the domain name system", ViolationCodes.INVALID)
        if (!serviceNames.matches(controlPlane)) fail(::controlPlane, SERVICE_MESSAGE, ViolationCodes.INVALID)
        if (!serviceNames.matches(authority)) fail(::authority, SERVICE_MESSAGE, ViolationCodes.INVALID)
        validateTimes()
    }

    private fun ValidationScope.validateTimes() {
        val isHeartbeatFitting = heartbeat in AgentBuilder.MIN_HEARTBEAT..AgentBuilder.MAX_HEARTBEAT
        if (!isHeartbeatFitting || heartbeat >= instanceTtl) {
            fail(::heartbeat, HEARTBEAT_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        val isRefreshFitting = bundleRefresh in AgentBuilder.MIN_BUNDLE_REFRESH..AgentBuilder.MAX_BUNDLE_REFRESH
        if (!isRefreshFitting) {
            fail(
                ::bundleRefresh,
                "must be between a second and an hour",
                ViolationCodes.OUT_OF_RANGE,
            )
        }
        val isSettleFitting = settle in Duration.ZERO..AgentBuilder.MAX_SETTLE
        if (!isSettleFitting) fail(::settle, "must be between zero and one minute", ViolationCodes.OUT_OF_RANGE)
        val isTtlFitting = instanceTtl in AgentBuilder.MIN_INSTANCE_TTL..AgentBuilder.MAX_INSTANCE_TTL
        if (isTtlFitting && instanceTtl.inWholeMilliseconds % MILLIS_PER_SECOND == 0L) return
        fail(::instanceTtl, "must be whole seconds between one second and five minutes", ViolationCodes.OUT_OF_RANGE)
    }

    override fun toString(): String = "AgentConfiguration($host, heartbeat=$heartbeat, ttl=$instanceTtl)"

    internal fun material(): Material = Material(
        crypto = checkNotNull(crypto) { UNVALIDATED },
        credentials = checkNotNull(credentials) { UNVALIDATED },
    )

    private companion object {
        private const val MILLIS_PER_SECOND: Long = 1_000L
        private const val UNVALIDATED: String = "Only a valid description is handed out"
        private const val HOST_MESSAGE: String = "must name the host of the mesh listener, in at most 253 characters"
        private const val SERVICE_MESSAGE: String = "must be the name of a service, such as control-plane"
        private const val HEARTBEAT_MESSAGE: String =
            "must be between 100 milliseconds and one minute, and shorter than the time to live of the instance"
    }
}
