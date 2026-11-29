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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import kotlin.time.Duration

/**
 * How the plugin [ControlPlane] keeps the registry of a mesh, as [ControlPlaneBuilder] describes it.
 *
 * Immutable.
 *
 * @property trustDomain the trust domain whose services the control plane serves.
 * @property admins the SPIFFE ids that may do everything, without a role binding.
 * @property instanceTtl how long an instance lives without a heartbeat unless it names another time.
 * @property leadership how long the leadership of the endpoint controller outlives a leader that stopped answering.
 * @since 1.0.0
 */
public class ControlPlaneConfiguration internal constructor(
    public val trustDomain: TrustDomain?,
    public val admins: Set<String>,
    public val instanceTtl: Duration,
    public val leadership: Duration,
) : Validatable {
    override fun ValidationScope.validate() {
        if (trustDomain == null) fail(::trustDomain, "must name a valid trust domain", ViolationCodes.INVALID)
        val domain = trustDomain
        val areAdminsMembers = domain == null || admins.all { admin -> isMember(admin, domain) }
        if (!areAdminsMembers) fail(::admins, "must be SPIFFE ids of the trust domain", ViolationCodes.INVALID)
        val isTtlFitting = instanceTtl in ControlPlaneBuilder.MIN_INSTANCE_TTL..ControlPlaneBuilder.MAX_INSTANCE_TTL
        if (!isTtlFitting) fail(::instanceTtl, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isLeadershipFitting = leadership in ControlPlaneBuilder.MIN_LEADERSHIP..ControlPlaneBuilder.MAX_LEADERSHIP
        if (!isLeadershipFitting) fail(::leadership, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    internal fun trustDomainOrThrow(): TrustDomain = checkNotNull(
        trustDomain,
    ) { "Only a valid description is handed out" }

    override fun toString(): String = "ControlPlaneConfiguration(${trustDomain?.name.orEmpty()}, admins=${admins.size})"

    private fun isMember(admin: String, domain: TrustDomain): Boolean {
        val parsed = SpiffeId.parse(admin)
        return parsed.getOrNull()?.memberOf(domain) == true
    }

    private companion object {
        private const val RANGE: String = "is out of its range"
    }
}
