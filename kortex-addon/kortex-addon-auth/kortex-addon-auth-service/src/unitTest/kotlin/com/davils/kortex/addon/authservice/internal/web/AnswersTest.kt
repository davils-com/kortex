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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.web.admin.AdminAnswers
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.withContext
import kotlin.time.Instant

private const val MISSING: String = "missing"
private const val UNAVAILABLE: String = "unavailable"
private val origin: Origin = Origin(network = "192.0.2.7", device = null)
private val answers: AdminAnswers<String> = AdminAnswers(
    invalid = { "invalid" },
    forbidden = { "forbidden" },
    missing = { MISSING },
    unavailable = { UNAVAILABLE },
)
private val verdicts: Verdicts<String> = Verdicts(missing = { MISSING }, unavailable = { UNAVAILABLE })

private fun visitOf(refusal: Refusal): Visit =
    Visit(desk = Outcome.Failure(refusal), origin = origin, at = Instant.fromEpochSeconds(0))

private fun inquiryOf(refusal: Refusal): Inquiry = Inquiry(
    desk = Outcome.Failure(refusal),
    origin = origin,
    query = Parameters(emptyList()),
    authorization = null,
    session = null,
    peer = null,
)

class AnswersTest : FunSpec({
    context("a tenant that cannot be opened") {
        test("is missing or unavailable, and nothing is done for it") {
            mapOf(Refusal.unknown to MISSING, Refusal.unavailable to UNAVAILABLE).forEach { (refusal, told) ->
                withContext(visitOf(refusal)) { answers.answer { error("asked") } } shouldBe told
                withContext(inquiryOf(refusal)) { verdicts.answer { _, _ -> error("asked") } } shouldBe told
            }
        }
    }

    context("a call beside the routes of the addon") {
        test("fails instead of answering for nobody") {
            shouldThrow<IllegalStateException> { currentVisit() }
            shouldThrow<IllegalStateException> { currentInquiry() }
        }
    }
})
