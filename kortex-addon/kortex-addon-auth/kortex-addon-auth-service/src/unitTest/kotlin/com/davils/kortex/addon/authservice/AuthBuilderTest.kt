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

package com.davils.kortex.addon.authservice

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.fixture.ringTextOf
import com.davils.kortex.core.configuration.KeyRingRotation
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val KEYS: String = "auth/keys"
private const val INDEX: String = "auth/index"
private const val PHRASE: String = "smtp/phrase"
private const val ANCHOR: String = "ca.crt"
private const val DOMAIN: String = "example.org"
private const val PAGE: String = "https://example.org/#{token}"
private const val SENDING: String = "synthetic phrase"
private val described: AuthPartyModel =
    AuthPartyModel(id = DOMAIN, name = "Example", allowedOrigins = listOf("https://$DOMAIN"))
private val sending: MessageSender = MessageSender { MessageOutcome.Delivered }

private fun mail(encryption: MailEncryption = MailEncryption.StartTls): AuthMailModel = AuthMailModel(
    host = "smtp.example.org",
    encryption = encryption,
    tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
    user = "login",
    passwordFile = PHRASE,
    sender = "login@example.org",
    links = MailLinks(verify = PAGE, reset = PAGE, invite = PAGE),
)

private fun rotation(): KeyRingRotation =
    KeyRingRotation(materials = MemoryMaterials().materials(), name = KEYS, interval = 1.seconds)

private fun codesOf(configure: AuthBuilder.() -> Unit): Set<String> {
    val builder = AuthBuilder()
    builder.configure()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.code.value.removePrefix("kortex.auth.") }.toSet()
}

private suspend fun filled(): MemoryMaterials {
    val materials = MemoryMaterials()
    materials.secret(name = KEYS, text = ringTextOf("k1"))
    materials.secret(name = INDEX, text = ringTextOf("i1"))
    materials.secret(name = PHRASE, text = SENDING)
    materials.anchor(ANCHOR, TestPki.create().anchor)
    return materials
}

class AuthBuilderTest : FunSpec({
    context("the block of the addon") {
        test("needs keys and one way to send mails") {
            codesOf { party = described } shouldBe setOf("missing-keys", "missing-sender")
            codesOf {
                party = described
                keys = rotation()
                index = rotation()
                sender = sending
                indicator = "Auth"
            } shouldBe setOf("invalid-name")
            codesOf {
                party = described
                keys = rotation()
                sender = sending
            } shouldBe setOf("missing-keys")
        }

        test("cannot be changed once it is built") {
            val builder = AuthBuilder()
            builder.party = described
            builder.keys = rotation()
            builder.index = rotation()
            builder.sender = sending
            builder.impact = Impact.Critical
            builder.template = MailTemplate { _, _ -> MailContent(subject = "a", text = "b") }
            val built = builder.build()
            "$built" shouldNotContain "k1"
            listOf<AuthBuilder.() -> Unit>(
                { party = AuthPartyModel() },
                { registration = AuthRegistrationModel() },
                { passwords = PasswordRules() },
                { login = AuthLoginModel() },
                { throttle = AuthThrottleModel() },
                { tenants = emptyMap() },
                { proxies = emptyList() },
                { knownPasswords = null },
                { keys = null },
                { index = null },
                { sender = null },
                { indicator = "a" },
                { impact = Impact.Degrading },
            ).forEach { change -> shouldThrow<IllegalStateException> { builder.change() } }
        }
    }

    context("the section") {
        test("reads its keys, its password and its certificates") {
            val prepared = AuthSection.prepare(AuthModel(party = described, mail = mail()), filled().materials())
            val builder = AuthBuilder()
            prepared.shouldBeInstanceOf<Outcome.Success<*>>()
            (prepared as Outcome.Success).value.applyTo(builder)
            builder.validate().errors shouldBe emptyList()
            val both = AuthBuilder()
            prepared.value.applyTo(both)
            both.sender = sending
            both.validate().isValid shouldBe false
        }

        test("tells when it sends mails in plain text") {
            AuthSection.isPlaintext(AuthModel()) shouldBe false
            AuthSection.isPlaintext(AuthModel(mail = mail())) shouldBe false
            AuthSection.isPlaintext(AuthModel(mail = mail(MailEncryption.Off))) shouldBe true
        }

        test("is refused when one of them is missing") {
            listOf(KEYS, INDEX, PHRASE, ANCHOR).forEach { name ->
                val materials = filled()
                materials.remove(name)
                val prepared = AuthSection.prepare(AuthModel(party = described, mail = mail()), materials.materials())
                prepared.shouldBeInstanceOf<Outcome.Failure<*>>()
            }
        }
    }
})
