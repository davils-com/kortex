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

package com.davils.kortex.network.enrollment

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.internal.HostAddress
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate

/**
 * How a service enrolls with the authority, as [EnrollmentBuilder] describes it.
 *
 * Its `toString` never shows the token.
 *
 * @property hosts the hosts of the bootstrap listeners of the authority, in the order they are asked.
 * @property port the port of every one that names none.
 * @property service the name of the service of the authority, whose SPIFFE id its certificate must name.
 * @property trustDomain the trust domain of the mesh.
 * @property anchors the authorities the mesh trusts, handed out with the token.
 * @param token the join token.
 * @property keyType the type of the new key.
 * @since 1.0.0
 */
public class EnrollmentConfiguration internal constructor(
    public val hosts: List<String>,
    public val port: Port,
    public val service: String,
    public val trustDomain: TrustDomain?,
    public val anchors: List<Certificate>,
    internal val token: SecretText?,
    public val keyType: KeyType,
) : Validatable {
    override fun ValidationScope.validate() {
        val isAddressed = hosts.isNotEmpty() && hosts.all { text -> HostAddress.parseOrNull(text) != null }
        if (!isAddressed) fail(::hosts, "must name the hosts of the authority", ViolationCodes.MISSING)
        val isBounded = hosts.size <= EnrollmentBuilder.MAX_HOSTS
        if (!isBounded) fail(::hosts, "must name fewer hosts", ViolationCodes.OUT_OF_RANGE)
        if (port == Port.MIN) fail(::port, "must name the port of the bootstrap listener", ViolationCodes.MISSING)
        if (service.isBlank()) fail(::service, "must name the service of the authority", ViolationCodes.MISSING)
        if (trustDomain == null) fail(::trustDomain, "must name a valid trust domain", ViolationCodes.MISSING)
        if (anchors.isEmpty()) fail(::anchors, "must name the authorities to trust", ViolationCodes.MISSING)
        if (token == null) fail(::token, "must hold the join token", ViolationCodes.MISSING)
        if (keyType !in MeshKeyTypes.allowed) fail(::keyType, MeshKeyTypes.message, ViolationCodes.INVALID_KEY_TYPE)
    }

    override fun toString(): String =
        "EnrollmentConfiguration($hosts:${port.value}, $service, ${trustDomain?.name.orEmpty()})"

    internal fun tokenOrThrow(): SecretText = checkNotNull(token) { UNVALIDATED }

    internal fun trustDomainOrThrow(): TrustDomain = checkNotNull(trustDomain) { UNVALIDATED }

    private companion object {
        private const val UNVALIDATED: String = "Only a valid description is handed out"
    }
}
