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

package com.davils.kortex.addon.authservice.internal

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.internal.authorization.AuthorizationRequest
import com.davils.kortex.addon.authservice.internal.permission.PolicyDocument
import com.davils.kortex.addon.authservice.internal.permission.PolicyRole
import com.davils.kortex.addon.authservice.internal.tenant.TenantSettings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val TELLER: String = "teller"
private const val STATE: String = "synthetic state"
private const val MINUTES: Int = 30
private val every: Json = Json { encodeDefaults = true }
private val end: Instant = Instant.fromEpochSeconds(1_800_000_000)
private val rules: List<AgentsRule> = listOf(AgentsRule("payment.refund"))
private val bare: PolicyRole = PolicyRole(name = TELLER, title = "Teller")
private val full: PolicyRole = PolicyRole(
    name = TELLER,
    title = "Teller",
    description = "Pays back",
    includes = listOf("reader"),
    allow = rules,
    deny = rules,
    isApprovalRequired = true,
    emergencyMinutes = MINUTES,
)
private val settings: TenantSettings = TenantSettings(
    registration = RegistrationMode.Closed,
    isSecondFactorRequired = true,
    minimumLength = 20,
    idleMinutes = MINUTES,
    longestMinutes = MINUTES,
    proofMinutes = MINUTES,
)

private fun <T> stored(serializer: KSerializer<T>, value: T): List<T> =
    listOf(Json, every).map { json -> json.decodeFromString(serializer, json.encodeToString(serializer, value)) }

class StoredFormsTest : FunSpec({
    context("what the database keeps as a document") {
        test("comes back as it was, with and without its defaults") {
            listOf(bare, full).forEach { role ->
                stored(PolicyRole.serializer(), role).forEach { read -> read shouldBe role }
            }
            val document = PolicyDocument(
                roles = listOf(full),
                exclusions = listOf(setOf(TELLER, "reader")),
                probingUntil = end,
            )
            listOf(PolicyDocument(), document).forEach { found ->
                stored(PolicyDocument.serializer(), found).forEach { read -> read shouldBe found }
            }
            listOf(TenantSettings(), settings).forEach { found ->
                stored(TenantSettings.serializer(), found).forEach { read -> read shouldBe found }
            }
            bare shouldNotBe full
        }

        test("keeps a request of an app, and shows none of its values") {
            val plain = AuthorizationRequest(
                redirect = "https://example.org",
                challenge = "challenge",
                scopes = setOf("openid"),
                audiences = emptySet(),
            )
            val asked = AuthorizationRequest(
                redirect = "https://example.org",
                challenge = "challenge",
                scopes = setOf("openid"),
                audiences = setOf("orders"),
                state = STATE,
                nonce = "nonce",
                prompts = setOf("login"),
                maximumAge = 5.minutes,
                assurance = Assurance.Multiple,
                loginHint = "ada",
            )
            stored(AuthorizationRequest.serializer(), plain).forEach { read -> read.state shouldBe null }
            stored(AuthorizationRequest.serializer(), asked).forEach { read ->
                read.state shouldBe STATE
                read.maximumAge shouldBe asked.maximumAge
                read.assurance shouldBe asked.assurance
                "$read" shouldBe "AuthorizationRequest([openid], [orders], [login])"
            }
        }
    }
})
