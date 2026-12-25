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

package com.davils.kortex.controlplane.authority

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.authority.internal.state.Tokens
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.RevocationFailure
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.RevocationReason
import com.davils.krypt.x509.request.CertificationRequest
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration

/**
 * The authority of a mesh as a service runs it: it hands out join tokens, issues X.509-SVIDs and revokes them, with
 * its state in etcd, so that every instance of the authority issues alike.
 *
 * Thread-safe.
 *
 * @property configuration how it issues.
 * @property trustDomain the trust domain whose SPIFFE ids it issues.
 * @since 1.0.0
 */
public class IssuingAuthority internal constructor(
    public val configuration: AuthorityConfiguration,
    public val trustDomain: TrustDomain,
    private val authority: CertificateAuthority,
    private val issuer: Issuer,
    private val tokens: Tokens,
    private val report: (AuthorityEvent) -> Unit = {},
) {
    /**
     * The authorities the mesh trusts.
     *
     * @since 1.0.0
     */
    public val anchors: List<Certificate> get() = configuration.anchors

    /**
     * The version of [anchors].
     *
     * @since 1.0.0
     */
    public val bundleSequence: Long get() = configuration.bundleSequence

    /**
     * Hands out a join token with which the service [service] enrolls once, as
     * `spiffe://<trust domain>/service/<service>`.
     *
     * @param service the name of the service.
     * @param ttl how long the token lives, between [AuthorityBuilder.MIN_TOKEN_TTL] and [AuthorityBuilder.MAX_TOKEN_TTL].
     * @return the token, or [AuthorityFailure.InvalidTtl] or [AuthorityFailure.Unavailable].
     * @throws IllegalArgumentException when [service] is no segment of a SPIFFE id.
     * @since 1.0.0
     */
    public suspend fun token(
        service: String,
        ttl: Duration = configuration.tokenTtl,
    ): Outcome<JoinToken, AuthorityFailure> = token(subject = trustDomain.idOf(SERVICE_SEGMENT, service), ttl = ttl)

    /**
     * Hands out a join token with which a service enrolls once as [subject], and publishes that it did as
     * [AuthorityEvent.JoinTokenCreated].
     *
     * @param subject the identity, of the trust domain of the authority.
     * @param ttl how long the token lives, between [AuthorityBuilder.MIN_TOKEN_TTL] and [AuthorityBuilder.MAX_TOKEN_TTL].
     * @return the token, or [AuthorityFailure.Denied] for an identity of another trust domain, [AuthorityFailure.InvalidTtl]
     *   or [AuthorityFailure.Unavailable].
     * @since 1.0.0
     */
    public suspend fun token(subject: SpiffeId, ttl: Duration): Outcome<JoinToken, AuthorityFailure> {
        val isFitting = ttl in AuthorityBuilder.MIN_TOKEN_TTL..AuthorityBuilder.MAX_TOKEN_TTL
        val isMember = subject.memberOf(trustDomain) && !subject.isTrustDomainId
        val refusal = AuthorityFailure.Denied.takeUnless { isMember }
            ?: AuthorityFailure.InvalidTtl.takeUnless { isFitting }
        return refusal?.let { found -> Outcome.Failure(found) } ?: created(subject, ttl)
    }

    /**
     * Issues an X.509-SVID for [subject] to the holder of the key of [request]; the names of the request are ignored.
     *
     * @param request the certification request, whose signature proves the key.
     * @param subject the identity, of the trust domain of the authority.
     * @return the certificate followed by the authorities between it and the anchors, or why it was refused.
     * @since 1.0.0
     */
    public suspend fun issue(
        request: CertificationRequest,
        subject: SpiffeId,
    ): Outcome<List<Certificate>, AuthorityFailure> {
        val isMember = subject.memberOf(trustDomain) && !subject.isTrustDomainId
        if (!isMember) return Outcome.Failure(AuthorityFailure.Denied)
        return issuer.issue(request = request, subject = subject)
    }

    /**
     * Revokes a certificate this authority issued; a revocation is final and shows in the next revocation list.
     *
     * @param serialNumber the serial number of the certificate.
     * @param reason why, or null.
     * @return nothing, or [AuthorityFailure.NotRevocable] or [AuthorityFailure.Unavailable].
     * @since 1.0.0
     */
    public suspend fun revoke(
        serialNumber: DerInteger,
        reason: RevocationReason? = null,
    ): Outcome<Unit, AuthorityFailure> =
        when (val revoked = authority.revoke(serialNumber = serialNumber, reason = reason)) {
            is Outcome.Success -> Outcome.Success(Unit)
            is Outcome.Failure -> Outcome.Failure(failureOf(revoked.failure))
        }

    internal suspend fun enrolled(token: String, request: ByteString): Outcome<List<Certificate>, AuthorityFailure> {
        val read = issuer.requestOf(request)?.takeIf { found -> issuer.isProven(found) }
            ?: return Outcome.Failure(AuthorityFailure.InvalidRequest)
        return when (val consumed = tokens.consume(token)) {
            is Outcome.Success -> issue(request = read, subject = consumed.value)
            is Outcome.Failure -> consumed
        }
    }

    internal suspend fun renewed(request: ByteString, subject: SpiffeId): Outcome<List<Certificate>, AuthorityFailure> {
        val read = issuer.requestOf(request) ?: return Outcome.Failure(AuthorityFailure.InvalidRequest)
        return issue(request = read, subject = subject)
    }

    private suspend fun created(subject: SpiffeId, ttl: Duration): Outcome<JoinToken, AuthorityFailure> {
        val by = currentPrincipal()?.id
        val created = tokens.create(subject = subject, ttl = ttl, by = by)
        val token = created.getOrNull()
        if (token != null) report(AuthorityEvent.JoinTokenCreated(id = token.id, subject = subject, by = by))
        return created
    }

    override fun toString(): String = "IssuingAuthority($trustDomain)"

    private fun failureOf(failure: RevocationFailure): AuthorityFailure =
        AuthorityFailure.Unavailable.takeIf { failure == RevocationFailure.RepositoryUnavailable }
            ?: AuthorityFailure.NotRevocable

    private companion object {
        private const val SERVICE_SEGMENT: String = "service"
    }
}
