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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.validate
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.network.server.Exposure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DOMAIN: String = "example.org"
private const val ORIGIN: String = "https://login.example.org"
private const val SENDER: String = "login@example.org"
private const val PAGE: String = "https://example.org/#{token}"
private const val PARTY: String = "Example"
private const val INVALID_DOMAIN: String = "invalid-domain"
private const val INVALID_NAME: String = "invalid-name"
private const val INVALID_SIZE: String = "invalid-size"
private const val LIST: String = "lists://known.txt"
private const val OTHER: String = "other"
private const val ACME: String = "acme"
private const val SHOP: String = "shop"
private const val SHOP_NAME: String = "The shop"
private const val INVALID_DURATION: String = "invalid-duration"
private const val INVALID_ORIGIN: String = "invalid-origin"
private const val INVALID_LINK: String = "invalid-link"
private const val LONG: Int = 254
private const val LONGEST_FILE: Int = 4_096
private val known: Map<String, String> = mapOf(ACME to "Acme")

private val party: AuthPartyModel = AuthPartyModel(
    id = DOMAIN,
    name = PARTY,
    isUserVerificationRequired = false,
    allowedOrigins = listOf(ORIGIN, "https://example.org:8443"),
)
private val field: RegistrationField = RegistrationField(
    name = "plan",
    kind = FieldKind.Choice,
    isRequired = true,
    isUnique = true,
    isSealed = true,
    isClaim = true,
    least = 1,
    most = 2,
    offered = listOf("free"),
    version = "1",
)
private val registration: AuthRegistrationModel = AuthRegistrationModel(
    mode = RegistrationMode.Approval,
    username = Presence.Off,
    email = Presence.Optional,
    phone = Presence.Required,
    confirmationTime = 1.hours,
    askedFields = listOf(RegistrationField(name = "company")),
)
private val login: AuthLoginModel = AuthLoginModel(
    isSecondFactorRequired = true,
    totp = TotpDigest.Sha256,
    attemptTime = 1.minutes,
    proofTime = 1.minutes,
    idleTime = 1.hours,
    longestTime = 1.days,
    parallelism = 1,
    queue = 0,
)
private val links: MailLinks = MailLinks(verify = PAGE, reset = PAGE, invite = PAGE)
private val mail: AuthMailModel = AuthMailModel(
    host = "smtp.example.org",
    port = 465,
    encryption = MailEncryption.Implicit,
    tls = TlsMaterial(anchorNames = listOf("ca.crt")),
    heloName = DOMAIN,
    user = "login",
    passwordFile = "smtp",
    sender = SENDER,
    senderName = "Example",
    links = links,
)
private val tokens: AuthTokenModel = AuthTokenModel(
    address = ORIGIN,
    loginPage = PAGE,
    algorithm = TokenAlgorithm.Es256,
    accessTime = 1.minutes,
    offlineTime = 1.days,
    keyAge = 1.days,
)
private val throttle: AuthThrottleModel = AuthThrottleModel(
    attempts = 3,
    recoveryTime = 1.days,
    networkAttempts = 10,
    networkRecoveryTime = 5.seconds,
    pause = 5.seconds,
    longestPause = 1.days,
    messages = 1,
    messageRecoveryTime = 1.days,
)
private val administration: AuthAdministrationModel = AuthAdministrationModel(
    auditTime = 90.days,
    isLeavingAllowed = false,
    allowedExposures = setOf(Exposure.Public),
    ownerCodes = mapOf(ACME to "owner"),
)
private val agent: AuthAgent =
    AuthAgent(peer = "spiffe://example.org/orders", audience = "orders", allowedTargets = setOf("payment"))
private val asked: RegistrationField = RegistrationField(
    name = "plan",
    kind = FieldKind.Choice,
    isRequired = true,
    isUnique = true,
    isSealed = true,
    isClaim = true,
    least = 1,
    most = 2,
    offered = listOf("small"),
    version = "1",
)
private val client: OAuthClient =
    OAuthClient(id = SHOP, name = SHOP_NAME, allowedRedirects = listOf("https://shop.example.org/callback"))
private val clients: Map<String, List<OAuthClient>> = mapOf(ACME to listOf(client))
private val rules: PasswordRules = PasswordRules(minimumLength = 8, maximumLength = 64, isPersonalRefused = false)
private val full: AuthModel = AuthModel(
    party = party,
    registration = registration,
    passwords = rules,
    login = login,
    tokens = tokens,
    administration = administration,
    mail = mail,
    keysFile = "a",
    indexFile = "b",
    knownPasswords = LIST,
    migration = MigrationMode.Validate,
    rotationInterval = 5.seconds,
    knownTenants = known,
    knownClients = clients,
    trustedProxies = listOf("10.0.0.0/8"),
)

private fun codesOf(value: Validatable): Set<String> {
    val errors = value.validate("auth").errors
    return errors.map { violation -> violation.code.value.removePrefix("kortex.auth.") }.toSet()
}

private fun <T> differ(empty: T, changed: List<T>) {
    changed.forEach { value -> value shouldNotBe empty }
    changed.toSet().size shouldBe changed.size
    empty?.equals(Any()) shouldBe false
}

class AuthModelTest : FunSpec({
    context("the section auth") {
        test("keeps its value over a round trip, and so does every part") {
            checkRoundTrips(serializer = AuthModel.serializer(), empty = AuthModel(), full = full)
            checkRoundTrips(serializer = AuthPartyModel.serializer(), empty = AuthPartyModel(), full = party)
            checkRoundTrips(
                serializer = AuthRegistrationModel.serializer(),
                empty = AuthRegistrationModel(),
                full = registration,
            )
            checkRoundTrips(serializer = AuthLoginModel.serializer(), empty = AuthLoginModel(), full = login)
            checkRoundTrips(
                serializer = AuthThrottleModel.serializer(),
                empty = AuthThrottleModel(),
                full = throttle,
            )
            checkRoundTrips(serializer = AuthTokenModel.serializer(), empty = AuthTokenModel(), full = tokens)
            checkRoundTrips(
                serializer = AuthAdministrationModel.serializer(),
                empty = AuthAdministrationModel(),
                full = administration,
            )
            checkRoundTrips(serializer = AuthAgent.serializer(), empty = AuthAgent(), full = agent)
            val every = Json { encodeDefaults = true }
            listOf(Json, every).forEach { json ->
                listOf(field, asked).forEach { listed ->
                    json.decodeFromString<RegistrationField>(json.encodeToString(listed)) shouldBe listed
                }
            }
            checkRoundTrips(serializer = AuthMailModel.serializer(), empty = AuthMailModel(), full = mail)
            checkRoundTrips(serializer = MailLinks.serializer(), empty = MailLinks(), full = links)
            checkRoundTrips(serializer = PasswordRules.serializer(), empty = PasswordRules(), full = rules)
        }

        test("tells every value from another") {
            differ(
                AuthModel(),
                listOf(
                    AuthModel(party = party),
                    AuthModel(registration = registration),
                    AuthModel(passwords = rules),
                    AuthModel(login = login),
                    AuthModel(throttle = throttle),
                    AuthModel(tokens = tokens),
                    AuthModel(administration = administration),
                    AuthModel(knownClients = clients),
                    AuthModel(mail = mail),
                    AuthModel(keysFile = OTHER),
                    AuthModel(indexFile = OTHER),
                    AuthModel(knownPasswords = OTHER),
                    AuthModel(migration = MigrationMode.Validate),
                    AuthModel(rotationInterval = 5.seconds),
                    AuthModel(knownTenants = known),
                    AuthModel(trustedProxies = listOf(OTHER)),
                ),
            )
            differ(AuthPartyModel(), listOf(AuthPartyModel(id = DOMAIN), AuthPartyModel(name = OTHER), party))
            differ(AuthRegistrationModel(), listOf(registration))
            differ(AuthLoginModel(), listOf(login))
            differ(AuthThrottleModel(), listOf(throttle))
            differ(AuthTokenModel(), listOf(tokens))
            differ(AuthMailModel(), listOf(mail))
            differ(AuthAdministrationModel(), listOf(administration))
            differ(MailLinks(), listOf(links))
            differ(PasswordRules(), listOf(rules))
            differ(field, listOf(RegistrationField(name = "plan")))
            differ(AuthAgent(), listOf(agent))
            "$agent" shouldContain """audience="orders", targets=["payment"]"""
        }

        test("shows its values") {
            full.toString() shouldContain "party=$party, registration=$registration"
            party.toString() shouldContain """origins=["$ORIGIN", """
            registration.toString() shouldContain "mode=Approval, username=Off"
            throttle.toString() shouldContain "attempts=3, recoveryTime=1d, networkAttempts=10"
            login.toString() shouldContain "isSecondFactorRequired=true, totp=Sha256"
            mail.toString() shouldContain """host="smtp.example.org", port=465, encryption=Implicit"""
            tokens.toString() shouldContain """address="$ORIGIN", loginPage="$PAGE", algorithm=Es256"""
            administration.toString() shouldContain "exposures=[Public], owners=[acme]"
            AuthModel().toString() shouldContain "mail=none"
        }
    }

    context("the check of the section") {
        test("accepts a described service") {
            codesOf(full) shouldBe emptySet()
            codesOf(AuthModel(party = party)) shouldBe emptySet()
            val origins = listOf("http://localhost:3000")
            val local = AuthPartyModel(id = "localhost", name = PARTY, allowedOrigins = origins)
            codesOf(local) shouldBe emptySet()
        }

        test("refuses a party without a domain, a name or a frontend of its own") {
            codesOf(AuthPartyModel()) shouldBe setOf(INVALID_DOMAIN, INVALID_NAME, INVALID_ORIGIN)
            listOf("Example.org", "a..b", "a".repeat(LONG)).forEach { id ->
                (INVALID_DOMAIN in codesOf(AuthPartyModel(id = id))) shouldBe true
            }
            listOf(
                "http://example.org",
                "https://example.com",
                "https://evilexample.org",
                "https://example.org/path",
                "http://localhost",
            ).forEach { origin ->
                val foreign = AuthPartyModel(id = DOMAIN, name = PARTY, allowedOrigins = listOf(origin))
                codesOf(foreign) shouldBe setOf(INVALID_ORIGIN)
            }
        }

        test("refuses a registration nobody can finish") {
            val nameless = AuthRegistrationModel(username = Presence.Off, email = Presence.Off)
            codesOf(nameless) shouldBe setOf("missing-name")
            codesOf(AuthRegistrationModel(confirmationTime = 1.minutes)) shouldBe setOf(INVALID_DURATION)
            val company = RegistrationField(name = "company")
            codesOf(AuthRegistrationModel(askedFields = listOf(company, company))) shouldBe setOf("invalid-field")
            val many = List(Limits.MAX_FIELDS + 1) { index -> RegistrationField(name = "f$index") }
            codesOf(AuthRegistrationModel(askedFields = many)) shouldBe setOf(INVALID_SIZE)
        }

        test("refuses times and sizes out of their range") {
            listOf(
                AuthLoginModel(attemptTime = 1.seconds),
                AuthLoginModel(proofTime = 2.days),
                AuthLoginModel(idleTime = 1.minutes),
                AuthLoginModel(longestTime = 500.days),
                AuthLoginModel(idleTime = 2.days, longestTime = 1.days),
                AuthThrottleModel(recoveryTime = 2.days),
                AuthThrottleModel(networkRecoveryTime = 1.milliseconds),
                AuthThrottleModel(messageRecoveryTime = 2.days),
                AuthThrottleModel(pause = 1.milliseconds),
                AuthThrottleModel(longestPause = 2.days),
                AuthThrottleModel(pause = 1.days, longestPause = 5.seconds),
                AuthModel(party = party, rotationInterval = 1.milliseconds),
            ).forEach { model -> codesOf(model) shouldBe setOf(INVALID_DURATION) }
            codesOf(AuthLoginModel(parallelism = 0, queue = -1)) shouldBe setOf(INVALID_SIZE)
            codesOf(AuthThrottleModel(attempts = 0, networkAttempts = 0, messages = 0)) shouldBe setOf(INVALID_SIZE)
        }

        test("refuses a mail server it cannot use") {
            codesOf(AuthMailModel()) shouldBe setOf(INVALID_DOMAIN, "invalid-address", INVALID_LINK)
            val alone = AuthMailModel(host = DOMAIN, sender = SENDER, links = links, user = "login")
            codesOf(alone) shouldBe setOf("missing-password")
            val spaced = AuthMailModel(host = "a b", port = 0, sender = SENDER, links = links)
            codesOf(spaced) shouldBe setOf(INVALID_DOMAIN, INVALID_SIZE)
            listOf("", "smtp/example", "a".repeat(LONG)).forEach { host ->
                codesOf(AuthMailModel(host = host, sender = SENDER, links = links)) shouldBe setOf(INVALID_DOMAIN)
            }
        }

        test("refuses tokens nobody can check or that live too long") {
            listOf(
                AuthTokenModel(accessTime = 2.hours),
                AuthTokenModel(offlineTime = 1.minutes),
                AuthTokenModel(keyAge = 1.hours),
            ).forEach { model -> codesOf(model) shouldBe setOf(INVALID_DURATION) }
            listOf("http://example.org", "$ORIGIN/", "example.org").forEach { address ->
                codesOf(AuthTokenModel(address = address)) shouldBe setOf(INVALID_ORIGIN)
            }
            listOf("http://example.org/#{token}", ORIGIN).forEach { page ->
                codesOf(AuthTokenModel(loginPage = page)) shouldBe setOf(INVALID_LINK)
            }
            val local = "http://localhost:3000"
            codesOf(AuthTokenModel(address = local, loginPage = "$local/#{token}")) shouldBe emptySet()
        }

        test("refuses an audit trail that is too short, and an owner without a tenant or a file") {
            codesOf(AuthAdministrationModel(auditTime = 30.days)) shouldBe setOf(INVALID_DURATION)
            val nameless = listOf("", " ", "a".repeat(LONGEST_FILE + 1))
            (listOf(mapOf("Acme" to "owner")) + nameless.map { file -> mapOf(ACME to file) }).forEach { owners ->
                codesOf(AuthAdministrationModel(ownerCodes = owners)) shouldBe setOf(INVALID_NAME)
            }
        }

        test("refuses clients of nobody, and two with one id") {
            listOf(
                mapOf("other" to listOf(client)),
                mapOf(ACME to listOf(client, client)),
                mapOf(ACME to listOf(OAuthClient(id = SHOP, name = SHOP_NAME))),
            ).forEach { listed ->
                val model = AuthModel(party = party, knownTenants = known, knownClients = listed)
                codesOf(model) shouldBe setOf("invalid-client")
            }
        }

        test("refuses two agents with one identity") {
            codesOf(AuthModel(party = party, knownAgents = listOf(agent))) shouldBe emptySet()
            codesOf(AuthModel(party = party, knownAgents = listOf(agent, agent))) shouldBe setOf("invalid-client")
        }

        test("refuses names, paths and networks it cannot read") {
            codesOf(AuthModel(party = party, keysFile = "", indexFile = "")) shouldBe setOf(INVALID_NAME)
            val long = "a".repeat(LONGEST_FILE + 1)
            codesOf(AuthModel(party = party, keysFile = long)) shouldBe setOf(INVALID_NAME)
            codesOf(AuthPartyModel(id = DOMAIN, name = long, allowedOrigins = listOf(ORIGIN))) shouldBe
                setOf(INVALID_NAME)
            codesOf(AuthModel(party = party, knownPasswords = "known")) shouldBe setOf("invalid-path")
            codesOf(AuthModel(party = party, trustedProxies = listOf("10.0.0.1/99"))) shouldBe setOf("invalid-network")
            listOf(mapOf("Acme" to "Acme"), mapOf(ACME to ""), mapOf(ACME to "A\n")).forEach { tenants ->
                codesOf(AuthModel(party = party, knownTenants = tenants)) shouldBe setOf(INVALID_NAME)
            }
        }
    }
})
