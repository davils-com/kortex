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
import com.davils.kortex.agent.internal.checkKeyType
import com.davils.kortex.agent.internal.checkPlace
import com.davils.kortex.agent.internal.checkServices
import com.davils.kortex.agent.internal.checkTimes
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import kotlin.time.Duration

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
        checkPlace(host = ::host, hostId = ::hostId, zone = ::zone)
        checkServices(::controlPlane, ::authority)
        checkKeyType(::keyType)
        checkTimes(heartbeat = ::heartbeat, instanceTtl = ::instanceTtl, bundleRefresh = ::bundleRefresh)
        val isSettleFitting = settle in Duration.ZERO..AgentBuilder.MAX_SETTLE
        if (!isSettleFitting) fail(::settle, "must be between zero and one minute", ViolationCodes.OUT_OF_RANGE)
    }

    override fun toString(): String = "AgentConfiguration($host, heartbeat=$heartbeat, ttl=$instanceTtl)"

    internal fun material(): Material = Material(
        crypto = checkNotNull(crypto) { UNVALIDATED },
        credentials = checkNotNull(credentials) { UNVALIDATED },
    )

    private companion object {
        private const val UNVALIDATED: String = "Only a valid description is handed out"
    }
}
