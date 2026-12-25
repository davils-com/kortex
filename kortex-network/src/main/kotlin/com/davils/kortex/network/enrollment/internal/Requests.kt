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

package com.davils.kortex.network.enrollment.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.authority.model.AuthorityIssued
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResult
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResult
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResult
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.TrustAnchors
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identities
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.name.GeneralName
import com.davils.krypt.x509.path.TrustAnchor
import com.davils.krypt.x509.request.CertificationRequests
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

internal class Requests(private val crypto: Crypto, private val keyType: KeyType) {
    private val certificates: Certificates = Certificates(crypto)

    suspend fun prepare(): Prepared {
        val pair = crypto.keys.generate(keyType)
        val signer = crypto.signatures.signer(pair.privateKey)
        val request = CertificationRequests(crypto).create(signer) { }
        return Prepared(pair = pair, request = Base64.encode(request.encoded.toByteArray()))
    }

    suspend fun enrolled(prepared: Prepared, result: AuthorityEnrollResult): Outcome<Enrolled, EnrollmentFailure> =
        when (result) {
            is AuthorityEnrollResult.Ok -> {
                issuedOf(prepared, result.body)
            }

            is AuthorityEnrollResult.Unauthorized -> {
                Outcome.Failure(EnrollmentFailure.Refused)
            }

            is AuthorityEnrollResult.BadRequest -> {
                Outcome.Failure(EnrollmentFailure.Denied)
            }

            is AuthorityEnrollResult.ServiceUnavailable -> {
                Outcome.Failure(EnrollmentFailure.Unavailable)
            }

            is AuthorityEnrollResult.Failed -> {
                Outcome.Failure(EnrollmentFailure.Unreachable)
            }

            is AuthorityEnrollResult.Unexpected, is AuthorityEnrollResult.Malformed -> {
                Outcome.Failure(
                    EnrollmentFailure.Malformed,
                )
            }
        }

    suspend fun renewed(prepared: Prepared, result: AuthorityRenewResult): Outcome<Enrolled, EnrollmentFailure> =
        when (result) {
            is AuthorityRenewResult.Ok -> {
                issuedOf(prepared, result.body)
            }

            is AuthorityRenewResult.Forbidden, is AuthorityRenewResult.BadRequest -> {
                Outcome.Failure(
                    EnrollmentFailure.Denied,
                )
            }

            is AuthorityRenewResult.ServiceUnavailable -> {
                Outcome.Failure(EnrollmentFailure.Unavailable)
            }

            is AuthorityRenewResult.Failed -> {
                Outcome.Failure(EnrollmentFailure.Unreachable)
            }

            is AuthorityRenewResult.Unexpected, is AuthorityRenewResult.Malformed -> {
                Outcome.Failure(
                    EnrollmentFailure.Malformed,
                )
            }
        }

    private suspend fun issuedOf(prepared: Prepared, issued: AuthorityIssued): Outcome<Enrolled, EnrollmentFailure> {
        val chain = issued.certificates.map(::certificateOf)
        val anchors = issued.authorities.map(::anchorOf)
        val isRead = chain.none { found -> found == null } && anchors.none { found -> found == null }
        val made = Identities(crypto).of(prepared.pair.privateKey, chain.filterNotNull())
        val identity = made.getOrNull()?.takeIf { isRead }
        val subject = identity?.let { found -> subjectOf(found.certificate) }
        val enrolled = subject?.let { named ->
            Enrolled(
                identity = identity,
                subject = named,
                anchors = anchors.filterNotNull(),
                sequence = issued.sequence,
            )
        }
        return enrolled?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(EnrollmentFailure.Malformed)
    }

    fun anchorsOf(result: AuthorityBundleResult): Outcome<TrustAnchors, EnrollmentFailure> = when (result) {
        is AuthorityBundleResult.Ok -> {
            anchorsOf(result.body)
        }

        is AuthorityBundleResult.Failed -> {
            Outcome.Failure(EnrollmentFailure.Unreachable)
        }

        is AuthorityBundleResult.Unexpected, is AuthorityBundleResult.Malformed -> {
            Outcome.Failure(
                EnrollmentFailure.Malformed,
            )
        }
    }

    private fun anchorsOf(bundle: AuthorityBundle): Outcome<TrustAnchors, EnrollmentFailure> {
        val read = bundle.authorities.map(::anchorOf)
        val anchors = read.filterNotNull().takeIf { found -> found.size == read.size }
        val trusted = anchors?.let { found -> TrustAnchors(anchors = found, sequence = bundle.sequence) }
        return trusted?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(EnrollmentFailure.Malformed)
    }

    private fun certificateOf(text: String): Certificate? {
        val der = isolated { Base64.decode(text) }.getOrNull() ?: return null
        return certificates.decode(ByteString(der)).getOrNull()
    }

    private fun anchorOf(text: String): Certificate? {
        val certificate = certificateOf(text) ?: return null
        return certificate.takeIf { isolated { TrustAnchor.of(certificate) }.isSuccess }
    }

    private fun subjectOf(certificate: Certificate): SpiffeId? {
        val names = certificate.extensions.subjectAlternativeNames
        val uri = names.filterIsInstance<GeneralName.Uri>().singleOrNull() ?: return null
        return SpiffeId.of(uri).getOrNull()
    }
}
