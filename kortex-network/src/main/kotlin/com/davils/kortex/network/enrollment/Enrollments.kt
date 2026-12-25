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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.network.api.authority.client.AuthorityCertificatesClient
import com.davils.kortex.network.api.authority.client.AuthorityEnrollmentClient
import com.davils.kortex.network.api.authority.client.AuthorityTrustClient
import com.davils.kortex.network.api.authority.model.AuthorityEnrollmentRequest
import com.davils.kortex.network.api.authority.model.AuthorityRenewalRequest
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.enrollment.internal.Prepared
import com.davils.kortex.network.enrollment.internal.Requests
import com.davils.kortex.network.enrollment.internal.bootstrapClient
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto

private val passing: Set<EnrollmentFailure> = setOf(EnrollmentFailure.Unreachable, EnrollmentFailure.Unavailable)

/**
 * Enrolls a service without a certificate with the authority of its mesh: it makes a new key, sends a certification
 * request with the join token to the bootstrap listener of the authority over TLS that trusts only the anchors and only
 * the SPIFFE id of the authority, and returns the issued certificate with its key. An instance of the authority that
 * cannot be reached or cannot issue now is passed over for the next host; an answer that refuses ends the enrollment.
 * The token counts as consumed, whatever the outcome; it is revealed only for the requests that carry it.
 *
 * @param crypto the primitives of krypt.
 * @param configure where the authority is, the token and the anchors.
 * @return the key with its certificate, or why the authority did not issue one.
 * @throws com.davils.kore.core.validation.report.ValidationException when the description is invalid.
 * @since 1.0.0
 */
public suspend fun enroll(
    crypto: Crypto,
    configure: EnrollmentBuilder.() -> Unit,
): Outcome<Enrolled, EnrollmentFailure> {
    val builder = EnrollmentBuilder()
    builder.configure()
    val settings = builder.build()
    val requests = Requests(crypto = crypto, keyType = settings.keyType)
    val prepared = requests.prepare()
    return bootstrapClient(crypto = crypto, settings = settings).use { client ->
        var outcome: Outcome<Enrolled, EnrollmentFailure> = Outcome.Failure(EnrollmentFailure.Unreachable)
        for (api in client.apis) {
            val body = requestOf(settings, prepared)
            val answer = AuthorityEnrollmentClient(api).enroll(body)
            outcome = requests.enrolled(prepared = prepared, result = answer)
            if (outcome.failureOrNull() !in passing) break
        }
        outcome
    }
}

private fun requestOf(settings: EnrollmentConfiguration, prepared: Prepared): AuthorityEnrollmentRequest {
    val token = settings.tokenOrThrow()
    return token.reveal { chars -> AuthorityEnrollmentRequest(token = String(chars), request = prepared.request) }
}

/**
 * Renews the certificate of a service over the mesh: it makes a new key and asks the authority, through the target
 * [service] of [clients], for a certificate of the SPIFFE id the service calls as. Hand the result to the TLS contexts
 * of the service with `TlsContext.rotate`.
 *
 * @param clients the clients of the service, which reach the authority with the current certificate.
 * @param crypto the primitives of krypt.
 * @param service the name of the service of the authority.
 * @param keyType the type of the new key, one TLS has a signature scheme for: P-256, P-384, P-521, Ed25519, Ed448 or
 *   RSA from 3072 bits on.
 * @return the new key with its certificate, or why the authority did not issue one.
 * @throws IllegalArgumentException when [keyType] is another one.
 * @since 1.0.0
 */
public suspend fun renew(
    clients: ServiceClients,
    crypto: Crypto,
    service: String = EnrollmentBuilder.DEFAULT_SERVICE,
    keyType: KeyType = KeyType.P256,
): Outcome<Enrolled, EnrollmentFailure> {
    require(keyType in MeshKeyTypes.allowed) { "The type of the key ${MeshKeyTypes.message}" }
    val requests = Requests(crypto = crypto, keyType = keyType)
    val prepared = requests.prepare()
    val api = clients.api(service) {
        isDefaultResilience = false
        isDefaultProtection = false
    }
    val result = AuthorityCertificatesClient(api).renew(AuthorityRenewalRequest(request = prepared.request))
    return requests.renewed(prepared = prepared, result = result)
}

/**
 * Reads the authorities the mesh trusts from the authority, through the target [service] of [clients], with their
 * version. An agent takes them only when their version is at least the highest it saw and they keep at least one of
 * the authorities it trusts, so that the anchors of a mesh can be rotated without a failed handshake.
 *
 * @param clients the clients of the service, which reach the authority with the current certificate.
 * @param crypto the primitives of krypt.
 * @param service the name of the service of the authority.
 * @return the authorities with their version, or why they could not be read.
 * @since 1.0.0
 */
public suspend fun trustBundle(
    clients: ServiceClients,
    crypto: Crypto,
    service: String = EnrollmentBuilder.DEFAULT_SERVICE,
): Outcome<TrustAnchors, EnrollmentFailure> {
    val requests = Requests(crypto = crypto, keyType = KeyType.P256)
    val result = AuthorityTrustClient(clients.api(service)).bundle()
    return requests.anchorsOf(result)
}
