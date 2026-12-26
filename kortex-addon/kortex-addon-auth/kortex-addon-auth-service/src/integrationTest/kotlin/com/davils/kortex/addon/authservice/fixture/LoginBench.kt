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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.account.NewAccount
import com.davils.kortex.addon.authservice.internal.factor.Authenticator
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.factor.Totp
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.Logins
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAssertion
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import com.davils.kortex.addon.authservice.internal.password.PasswordInspection
import com.davils.kortex.addon.authservice.internal.password.PasswordWork
import com.davils.kortex.addon.authservice.internal.password.Passwords
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.NewTenant
import com.davils.kortex.addon.authservice.internal.tenant.Tenants
import com.davils.kortex.core.configuration.KeyRing
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.environment
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.uuid.Uuid

internal class LoginBench private constructor(val database: Database, val tools: Toolbox, val clock: TestClock) {
    val tenants: TenantDatabase = TenantDatabase(database)
    val tenantId: Uuid = Uuid.random()
    val origin: Origin = Origin(network = "192.0.2.7", device = "Firefox")

    val inspection: PasswordInspection = PasswordInspection(PasswordRules()) { password ->
        password.reveal { text -> text.concatToString() == KNOWN }
    }

    val guard: Guard = Guard(tools, rulesOf())

    fun logins(rules: LoginRules = rulesOf()): Logins = Logins(database = tenants, tools = tools, rules = rules)

    suspend fun login(
        password: String,
        rules: LoginRules = rulesOf(),
        name: String = NAME,
        device: SecretText? = null,
    ): LoginResult {
        val from = Origin(network = origin.network, device = origin.device, token = device)
        val secret = SecretText.of(password)
        val outcome = logins(rules).start(tenant = tenantId, name = name, password = secret, origin = from)
        return outcome.orThrow()
    }

    suspend fun confirm(token: SecretText, method: Method, code: String): LoginResult {
        val factor = PresentedFactor.Code(method, code)
        val outcome = logins().confirm(tenant = tenantId, token = token, factor = factor, origin = origin)
        return outcome.orThrow()
    }

    suspend fun confirm(token: SecretText, assertion: PasskeyAssertion): LoginResult {
        val factor = PresentedFactor.Key(assertion)
        val outcome = logins().confirm(tenant = tenantId, token = token, factor = factor, origin = origin)
        return outcome.orThrow()
    }

    suspend fun account(state: AccountState = AccountState.Active, email: String? = null, name: String = NAME): Uuid {
        val address = email?.let { text -> Identifier.of(IdentifierKind.Email, text) }
        val account = NewAccount(
            id = Uuid.random(),
            state = state,
            identifiers = listOfNotNull(Identifier.of(IdentifierKind.Username, name), address),
            password = tools.passwords.hash(SecretText.of(PHRASE)),
        )
        within {
            val accounts = Accounts(this, tenantId)
            accounts.add(account, clock.now())
            address?.let { found -> accounts.verify(account.id, found, clock.now()) }
        }
        return account.id
    }

    suspend fun authenticator(account: Uuid) {
        val id = Uuid.random()
        val purpose = Authenticator.purpose(tenant = tenantId, account = account, id = id)
        val sealed = tools.sealing.seal(ByteString(SEED), purpose)
        val added = Authenticator(id = id, sealed = sealed, digest = TotpDigest.Sha1, lastStep = null)
        within {
            val factors = Factors(transaction = this, tenant = tenantId, account = account)
            factors.add(authenticator = added, label = "Phone", at = clock.now())
            check(factors.use(authenticator = id, step = 1, at = clock.now()))
        }
    }

    suspend fun code(): String {
        val totp = Totp(tools.crypto, TotpDigest.Sha1)
        return totp.codeAt(SecretBytes.copyOf(SEED), totp.stepAt(clock.now()))
    }

    suspend fun codeOf(secret: SecretText): String {
        val bits = secret.reveal { text ->
            text.joinToString("") { character ->
                val digits = ALPHABET.indexOf(character).toString(2)
                digits.padStart(GROUP, '0')
            }
        }
        val bytes = bits.chunked(Byte.SIZE_BITS).map { byte -> byte.toInt(2).toByte() }
        val totp = Totp(tools.crypto, TotpDigest.Sha1)
        return totp.codeAt(SecretBytes.copyOf(bytes.toByteArray()), totp.stepAt(clock.now()))
    }

    suspend fun recoveryCodes(account: Uuid): List<String> {
        val codes = tools.recovery.next(2)
        val pepper = tools.peppers().current
        val digests = codes.mapNotNull { code ->
            tools.recovery.digestOrNull(code = code, account = "$account", pepper = pepper)
        }
        within { Factors(transaction = this, tenant = tenantId, account = account).replaceRecovery(digests, pepper.id) }
        return codes
    }

    suspend fun resume(token: SecretText, rules: LoginRules = rulesOf()): Session? {
        val digest = checkNotNull(tools.tokens.digestOrNull(token))
        return within {
            val sessions = Sessions(transaction = this, tenant = tenantId, rules = rules.session)
            sessions.resume(digest, clock.now())
        }
    }

    suspend fun mailed(): List<Pair<String, SecretText?>> {
        val found = statement("select id, kind, sealed from kortex_auth.messages order by created_at, id")
        val rows = within {
            query(found) { row ->
                Triple(row["id", SqlType.Uuid], row["kind", SqlType.Text], ByteString(row["sealed", SqlType.Bytea]))
            }.bind()
        }
        return rows.map { (id, kind, sealed) ->
            val opened = tools.sealing.open(sealed, Messages.purpose(tenantId, id)).getOrNull()
            val content = Json.parseToJsonElement(checkNotNull(opened).decodeToString()).jsonObject
            val token = content.getValue("token").jsonPrimitive.contentOrNull
            kind to token?.let { text -> SecretText.of(text) }
        }
    }

    suspend fun execute(text: String) {
        val _ = within { execute(statement(text)).bind() }
    }

    suspend fun <T> within(block: suspend Transaction.() -> T): T {
        val outcome = tenants.write(tenantId, block)
        return outcome.orThrow()
    }

    companion object {
        const val NAME: String = "miriam"
        const val PHRASE: String = "a phrase for the tests"
        private const val ALPHABET: String = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private const val GROUP: Int = 5
        const val KNOWN: String = "1234567890123"
        private val SEED: ByteArray = "12345678901234567890".encodeToByteArray()

        suspend fun of(database: Database, ring: KeyRing = ringOf("k1"), parallel: Int = 4): LoginBench {
            val clock = TestClock()
            val bench = LoginBench(database = database, tools = toolsOf(ring, clock, parallel), clock = clock)
            val tenant = NewTenant(id = bench.tenantId, slug = "t-${bench.tenantId}", name = "Acme")
            checkNotNull(database.transaction { Tenants(this).add(tenant, clock.now()) }.getOrNull())
            return bench
        }

        suspend fun toolsOf(ring: KeyRing, clock: TestClock, parallel: Int = 4, waiting: Int = 100): Toolbox {
            val crypto = Crypto(environment { this.clock = clock })
            val passwords = Passwords(
                crypto = crypto,
                work = PasswordWork(parallel = parallel, waiting = waiting),
                peppers = { ring },
                decoy = Passwords.decoy(crypto, ring.current),
            )
            return Toolbox(
                crypto = crypto,
                clock = clock,
                index = ring.current,
                peppers = { ring },
                passwords = passwords,
                sealing = Sealing(crypto) { ring },
            )
        }
    }
}

internal fun <T> Outcome<T, DatabaseFailure>.orThrow(): T = when (this) {
    is Outcome.Success -> value
    is Outcome.Failure -> error("The transaction failed: $failure")
}

internal fun rulesOf(session: SessionRules = SessionRules(), isSecondFactorRequired: Boolean = false): LoginRules =
    LoginRules(
        party = RelyingParty(id = SoftKey.PARTY, name = "Example", origins = setOf(SoftKey.ORIGIN)),
        session = session,
        isSecondFactorRequired = isSecondFactorRequired,
    )
