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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Attributes
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

private const val NAME: String = LoginBench.NAME
private const val MAIL: String = "miriam@example.org"
private const val NUMBER: String = "number"
private const val VERIFY: String = "verify-address"
private const val RIVALS: Int = 4
private const val MAILS: Int = 3
private const val FREE: Int = 5
private const val OTHER: String = "other"

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private fun request(
    name: String? = NAME,
    mail: String? = MAIL,
    number: String? = null,
    invitation: SecretText? = null,
    password: String = LoginBench.PHRASE,
): RegistrationRequest = RegistrationRequest(
    identifiers = buildMap {
        name?.let { text -> put(IdentifierKind.Username, text) }
        mail?.let { text -> put(IdentifierKind.Email, text) }
    },
    password = SecretText.of(password),
    fields = listOfNotNull(number).associate { text -> NUMBER to JsonPrimitive(text) },
    invitation = invitation,
)

private fun LoginBench.registrations(rules: RegistrationRules): Registrations = Registrations(
    database = tenants,
    tools = tools,
    rules = rules,
    guard = guard,
    inspection = inspection,
)

private suspend fun LoginBench.register(
    request: RegistrationRequest,
    rules: RegistrationRules = RegistrationRules(),
): RegistrationResult {
    val outcome = registrations(rules).register(tenant = tenantId, request = request, origin = origin)
    return outcome.orThrow()
}

private suspend fun LoginBench.verify(
    token: SecretText?,
    rules: RegistrationRules = RegistrationRules(),
    password: String = LoginBench.PHRASE,
): VerificationResult {
    val outcome = registrations(rules).verify(
        tenant = tenantId,
        token = token.shouldNotBeNull(),
        password = SecretText.of(password),
        origin = origin,
    )
    return outcome.orThrow()
}

private fun VerificationResult.state(): AccountState = shouldBeInstanceOf<VerificationResult.Verified>().state

private suspend fun LoginBench.invite(mail: String): SecretText {
    val token = tools.tokens.next()
    issue(Ticket(purpose = TicketPurpose.Invite, account = null, subject = mail), token)
    return token
}

private suspend fun LoginBench.issue(ticket: Ticket, token: SecretText) {
    val digest = tools.tokens.digestOrNull(token).shouldNotBeNull()
    within {
        val at = clock.now()
        Tickets(this, tenantId).issue(ticket = ticket, digest = digest, at = at, expiresAt = at + 1.hours)
    }
}

class RegistrationsTest : FunSpec({
    context("a registration") {
        test("lets the user in once the mail address is verified, with the token of the mail and only once") {
            bench { bench ->
                bench.register(request()) shouldBe RegistrationResult.MessageSent
                val early = bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.NotActive>()
                early.state shouldBe AccountState.Unverified
                val (kind, token) = bench.mailed().single()
                kind shouldBe VERIFY
                bench.verify(bench.tools.tokens.next()) shouldBe VerificationResult.Refused
                bench.verify(SecretText.of("x")) shouldBe VerificationResult.Refused
                bench.verify(token).state() shouldBe AccountState.Active
                bench.verify(token) shouldBe VerificationResult.Refused
                bench.login(LoginBench.PHRASE, name = MAIL).shouldBeInstanceOf<LoginResult.SignedIn>()
            }
        }

        test("never tells that a mail address has an account, not even through a user name that is taken") {
            bench { bench ->
                bench.register(request())
                bench.verify(bench.mailed().single().second).state() shouldBe AccountState.Active
                bench.register(request(name = OTHER)) shouldBe RegistrationResult.MessageSent
                val kinds = bench.mailed().map { (kind, _) -> kind }
                kinds.toSet() shouldBe setOf(VERIFY, "already-registered")
                bench.login(LoginBench.PHRASE, name = OTHER) shouldBe LoginResult.Refused
                listOf(MAIL, "new@example.org").forEach { mail ->
                    val refused = bench.register(request(mail = mail)).shouldBeInstanceOf<RegistrationResult.Invalid>()
                    refused.fields shouldBe mapOf("username" to FieldProblem.Taken)
                }
            }
        }

        test("gives an address to the first who proves it") {
            bench { bench ->
                bench.register(request()) shouldBe RegistrationResult.MessageSent
                bench.register(request(name = OTHER)) shouldBe RegistrationResult.MessageSent
                val (first, second) = bench.mailed().map { (_, token) -> token }
                bench.verify(first).state() shouldBe AccountState.Active
                bench.verify(second) shouldBe VerificationResult.Refused
            }
        }

        test("is not proven by a ticket that names no address") {
            bench { bench ->
                val account = bench.account(state = AccountState.Unverified)
                val token = bench.tools.tokens.next()
                val ticket = Ticket(purpose = TicketPurpose.Verify, account = account, subject = null)
                bench.issue(ticket, token)
                bench.verify(token) shouldBe VerificationResult.Refused
            }
        }

        test("gives an address to nobody who does not know the password, however often it is guessed") {
            bench { bench ->
                bench.register(request())
                val token = bench.mailed().single().second
                repeat(FREE) { bench.verify(token, password = OTHER) shouldBe VerificationResult.Refused }
                bench.verify(token).shouldBeInstanceOf<VerificationResult.Throttled>()
                bench.clock.advance(1.hours)
                bench.verify(token).state() shouldBe AccountState.Active
            }
        }

        test("reports every problem at once and stores nothing") {
            bench { bench ->
                val rules = RegistrationRules(fields = listOf(RegistrationField(name = NUMBER, isRequired = true)))
                val refused = bench.register(request(name = "a b", mail = null, password = "x"), rules)
                val invalid = refused.shouldBeInstanceOf<RegistrationResult.Invalid>()
                invalid.fields shouldBe mapOf(
                    "username" to FieldProblem.Malformed,
                    "email" to FieldProblem.Missing,
                    NUMBER to FieldProblem.Missing,
                )
                invalid.password shouldBe setOf(PasswordProblem.TooShort)
                val known = bench.register(request(password = LoginBench.KNOWN))
                known.shouldBeInstanceOf<RegistrationResult.Invalid>().password shouldBe setOf(PasswordProblem.Known)
                bench.mailed() shouldBe emptyList()
            }
        }

        test("sends few mails to one address") {
            bench { bench ->
                val results = List(RIVALS) { index -> bench.register(request(name = "user$index")) }
                results.take(MAILS).forEach { result -> result shouldBe RegistrationResult.MessageSent }
                results.last().shouldBeInstanceOf<RegistrationResult.Throttled>()
                bench.mailed().size shouldBe MAILS
            }
        }

        test("keeps a unique value unique, encrypted or not, also for registrations at the same time") {
            bench { bench ->
                val field = RegistrationField(name = NUMBER, isUnique = true, isSealed = true)
                val rules = RegistrationRules(fields = listOf(field))
                val results = coroutineScope {
                    val rivals = List(RIVALS) { index ->
                        async {
                            val sent = request(name = "user$index", mail = "u$index@example.org", number = "K-7")
                            bench.register(sent, rules)
                        }
                    }
                    rivals.awaitAll()
                }
                results.count { result -> result == RegistrationResult.MessageSent } shouldBe 1
                val refused = results.filterIsInstance<RegistrationResult.Invalid>()
                refused.map { result -> result.fields }.toSet() shouldBe setOf(mapOf(NUMBER to FieldProblem.Taken))
                val stored = bench.within {
                    val query = statement("select id from kortex_auth.accounts")
                    val account = single(query) { row -> row["id", SqlType.Uuid] }.bind()
                    val id: Uuid = account.shouldNotBeNull()
                    val attributes = Attributes(transaction = this, tenant = bench.tenantId, account = id)
                    attributes.load().single()
                }
                stored.value shouldBe null
                stored.sealed.shouldNotBeNull()
            }
        }
    }

    context("the mode of a tenant") {
        test("closes the registration or lets an administrator admit the user") {
            bench { bench ->
                val closed = RegistrationRules(mode = RegistrationMode.Closed)
                bench.register(request(), closed) shouldBe RegistrationResult.NotAllowed
                val approving = RegistrationRules(mode = RegistrationMode.Approval)
                bench.register(request(), approving) shouldBe RegistrationResult.MessageSent
                bench.verify(bench.mailed().single().second, approving).state() shouldBe AccountState.Waiting
            }
        }

        test("admits an invited user at once, once and only with the invited address") {
            bench { bench ->
                val rules = RegistrationRules(mode = RegistrationMode.Invitation)
                bench.register(request(), rules) shouldBe RegistrationResult.NotAllowed
                val unknown = request(invitation = bench.tools.tokens.next())
                bench.register(unknown, rules) shouldBe RegistrationResult.NotAllowed
                val invited = request(invitation = bench.invite(MAIL))
                bench.register(invited, rules).shouldBeInstanceOf<RegistrationResult.Created>()
                bench.login(LoginBench.PHRASE, name = MAIL).shouldBeInstanceOf<LoginResult.SignedIn>()
                val stolen = request(name = "thief", mail = "t@example.org", invitation = bench.invite("a@example.org"))
                bench.register(stolen, rules) shouldBe RegistrationResult.NotAllowed
                val named = RegistrationRules(
                    mode = RegistrationMode.Invitation,
                    identifiers = mapOf(IdentifierKind.Username to Presence.Required),
                )
                val nameless = request(name = "nobody", mail = null, invitation = bench.invite("b@example.org"))
                bench.register(nameless, named) shouldBe RegistrationResult.NotAllowed
            }
        }

        test("may do without a mail address") {
            bench { bench ->
                val rules = RegistrationRules(
                    identifiers = mapOf(IdentifierKind.Username to Presence.Required),
                )
                val created = bench.register(request(mail = null), rules)
                created.shouldBeInstanceOf<RegistrationResult.Created>().state shouldBe AccountState.Active
                val refused = bench.register(request(name = OTHER), rules)
                refused.shouldBeInstanceOf<RegistrationResult.Invalid>().fields shouldBe
                    mapOf("email" to FieldProblem.Unknown)
            }
        }
    }
})
