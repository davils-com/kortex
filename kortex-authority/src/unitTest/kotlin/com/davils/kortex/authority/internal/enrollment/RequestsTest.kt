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

package com.davils.kortex.authority.internal.enrollment

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.authority.EnrollmentFailure
import com.davils.kortex.authority.api.model.AuthorityError
import com.davils.kortex.authority.api.model.AuthorityErrorCode
import com.davils.kortex.authority.api.model.AuthorityIssued
import com.davils.kortex.authority.api.operation.AuthorityEnrollResult
import com.davils.kortex.authority.api.operation.AuthorityRenewResult
import com.davils.kortex.authority.fixture.rootOf
import com.davils.krypt.core.algorithm.KeyType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlin.io.encoding.Base64

private const val STATUS: Int = 418

private val error: AuthorityError = AuthorityError(code = AuthorityErrorCode.UNAVAILABLE)

class RequestsTest : FunSpec({
    context("the answer of an authority") {
        test("becomes the failure of an enrollment or a renewal") {
            val root = rootOf()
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
            val root = rootOf()
            val requests = Requests(crypto = root.crypto, keyType = KeyType.P256)
            val prepared = requests.prepare()
            val anchor = Base64.Default.encode(root.certificate.encoded.toByteArray())
            val answers = listOf(
                AuthorityIssued(certificates = listOf("!!!!"), authorities = listOf(anchor)),
                AuthorityIssued(certificates = listOf("AQID"), authorities = listOf(anchor)),
                AuthorityIssued(certificates = listOf(anchor), authorities = listOf(anchor)),
                AuthorityIssued(certificates = listOf(anchor), authorities = listOf("AQID")),
            )
            answers.forEach { issued ->
                val result = AuthorityRenewResult.Ok(issued, Headers.Empty)
                requests.renewed(prepared, result).failureOrNull() shouldBe EnrollmentFailure.Malformed
            }
        }
    }
})
