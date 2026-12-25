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

package com.davils.kortex.network.enrollment.internal

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityErrorCode
import com.davils.kortex.network.api.authority.model.AuthorityIssued
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResult
import com.davils.kortex.network.api.authority.operation.AuthorityEnrollResult
import com.davils.kortex.network.api.authority.operation.AuthorityRenewResult
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

private const val STATUS: Int = 418

private val error: AuthorityError = AuthorityError(code = AuthorityErrorCode.UNAVAILABLE)

private const val SEQUENCE: Long = 3L
private const val ORDERS: String = "orders"
private const val P256_CURVE: String = "06082a8648ce3d030107"
private const val UNKNOWN_CURVE: String = "06082a8648ce3d030101"

private fun textOf(certificate: Certificate): String = Base64.encode(certificate.encoded.toByteArray())

private fun unusable(certificate: Certificate): String {
    val known = certificate.encoded.toByteArray().toHexString()
    return Base64.encode(known.replace(oldValue = P256_CURVE, newValue = UNKNOWN_CURVE).hexToByteArray())
}

class RequestsTest : FunSpec({
    context("the answer of an authority") {
        test("becomes the failure of an enrollment or a renewal") {
            val root = TestFederation.create()
            val requests = Requests(crypto = root.crypto, keyType = KeyType.P256)
            val prepared = requests.prepare()
            val enrollments = listOf(
                AuthorityEnrollResult.Unauthorized(error, Headers.Empty) to EnrollmentFailure.Refused,
                AuthorityEnrollResult.BadRequest(error, Headers.Empty) to EnrollmentFailure.Denied,
                AuthorityEnrollResult.ServiceUnavailable(error, Headers.Empty) to EnrollmentFailure.Unavailable,
                AuthorityEnrollResult.Failed(CallFailure.TimedOut) to EnrollmentFailure.Unreachable,
                AuthorityEnrollResult.Unexpected(STATUS, Headers.Empty, ByteString()) to EnrollmentFailure.Malformed,
                AuthorityEnrollResult.Malformed(STATUS, "reason") to EnrollmentFailure.Malformed,
            )
            enrollments.forEach { (result, failure) ->
                val checked2 = requests
                    .enrolled(
                        prepared,
                        result,
                    )
                checked2.failureOrNull() shouldBe failure
            }
            val renewals = listOf(
                AuthorityRenewResult.Forbidden(error, Headers.Empty) to EnrollmentFailure.Denied,
                AuthorityRenewResult.BadRequest(error, Headers.Empty) to EnrollmentFailure.Denied,
                AuthorityRenewResult.ServiceUnavailable(error, Headers.Empty) to EnrollmentFailure.Unavailable,
                AuthorityRenewResult.Failed(CallFailure.TimedOut) to EnrollmentFailure.Unreachable,
                AuthorityRenewResult.Unexpected(STATUS, Headers.Empty, ByteString()) to EnrollmentFailure.Malformed,
                AuthorityRenewResult.Malformed(STATUS, "reason") to EnrollmentFailure.Malformed,
            )
            renewals.forEach { (result, failure) ->
                val checked1 = requests
                    .renewed(
                        prepared,
                        result,
                    )
                checked1.failureOrNull() shouldBe failure
            }
        }

        test("is malformed when it holds no certificate for the key of the request") {
            val root = TestFederation.create()
            val requests = Requests(crypto = root.crypto, keyType = KeyType.P256)
            val prepared = requests.prepare()
            val anchor = Base64.encode(root.certificate.encoded.toByteArray())
            val answers = listOf(
                AuthorityIssued(certificates = listOf("!!!!"), authorities = listOf(anchor), sequence = 0L),
                AuthorityIssued(certificates = listOf("AQID"), authorities = listOf(anchor), sequence = 0L),
                AuthorityIssued(certificates = listOf(anchor), authorities = listOf(anchor), sequence = 0L),
                AuthorityIssued(certificates = listOf(anchor), authorities = listOf("AQID"), sequence = 0L),
            )
            answers.forEach { issued ->
                val result = AuthorityRenewResult.Ok(issued, Headers.Empty)
                requests.renewed(prepared, result).failureOrNull() shouldBe EnrollmentFailure.Malformed
            }
        }

        test("is malformed when it names an anchor whose key cannot be used") {
            val pki = TestPki.create()
            val requests = Requests(crypto = Crypto(), keyType = KeyType.P256)
            val prepared = requests.prepare()
            val named = textOf(pki.certificateOf(ORDERS, prepared.pair.publicKey))
            val anchors = listOf(textOf(pki.certificate), unusable(pki.certificate))
            val issued = AuthorityIssued(certificates = listOf(named), authorities = anchors, sequence = SEQUENCE)
            val renewal = requests.renewed(prepared, AuthorityRenewResult.Ok(issued, Headers.Empty))
            renewal.failureOrNull() shouldBe EnrollmentFailure.Malformed
            val bundle = AuthorityBundle(authorities = anchors, sequence = SEQUENCE)
            val read = requests.anchorsOf(AuthorityBundleResult.Ok(bundle, Headers.Empty))
            read.failureOrNull() shouldBe EnrollmentFailure.Malformed
        }

        test("holds the certificate of its key and is malformed when that names no SPIFFE id") {
            val pki = TestPki.create()
            val requests = Requests(crypto = Crypto(), keyType = KeyType.P256)
            val prepared = requests.prepare()
            val anchor = textOf(pki.certificate)
            val named = textOf(pki.certificateOf(ORDERS, prepared.pair.publicKey))
            val accepted = AuthorityRenewResult.Ok(
                AuthorityIssued(certificates = listOf(named), authorities = listOf(anchor), sequence = SEQUENCE),
                Headers.Empty,
            )
            val enrolled = checkNotNull(requests.renewed(prepared, accepted).getOrNull())
            enrolled.subject shouldBe pki.idOf(ORDERS)
            enrolled.sequence shouldBe SEQUENCE
            enrolled.anchors shouldBe listOf(pki.certificate)
            val unnamed = textOf(pki.serverCertificateOf("client.test", prepared.pair.publicKey))
            val refused = AuthorityRenewResult.Ok(
                AuthorityIssued(certificates = listOf(unnamed), authorities = listOf(anchor), sequence = SEQUENCE),
                Headers.Empty,
            )
            requests.renewed(prepared, refused).failureOrNull() shouldBe EnrollmentFailure.Malformed
        }
    }

    context("the authorities a mesh trusts") {
        test("are read with their version, and what breaks the format or fails is named") {
            val root = TestFederation.create()
            val requests = Requests(crypto = root.crypto, keyType = KeyType.P256)
            val anchor = Base64.encode(root.certificate.encoded.toByteArray())
            val read = requests.anchorsOf(
                AuthorityBundleResult.Ok(
                    AuthorityBundle(authorities = listOf(anchor), sequence = SEQUENCE),
                    Headers.Empty,
                ),
            )
            read.getOrNull()?.sequence shouldBe SEQUENCE
            read.getOrNull()?.anchors shouldBe listOf(root.certificate)
            val broken = AuthorityBundleResult.Ok(
                AuthorityBundle(authorities = listOf(anchor, "AQID"), sequence = SEQUENCE),
                Headers.Empty,
            )
            requests.anchorsOf(broken).failureOrNull() shouldBe EnrollmentFailure.Malformed
            val failed = AuthorityBundleResult.Failed(CallFailure.TimedOut)
            requests.anchorsOf(failed).failureOrNull() shouldBe EnrollmentFailure.Unreachable
            val odd = AuthorityBundleResult.Malformed(status = 200, reason = "odd")
            requests.anchorsOf(odd).failureOrNull() shouldBe EnrollmentFailure.Malformed
            val unknown = AuthorityBundleResult.Unexpected(
                status = 418,
                headers = Headers.Empty,
                content = ByteString(),
            )
            requests.anchorsOf(unknown).failureOrNull() shouldBe EnrollmentFailure.Malformed
        }
    }
})
