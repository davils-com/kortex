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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.client.ClientChecks
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Records
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.Addresses
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant

private const val PUSHED: String = "urn:ietf:params:oauth:request_uri:"
private const val APPROVED: String = "client.approve"

internal class Authorizing(
    private val owner: Tenant,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: TokenRules,
    private val guard: Guard,
) {
    private val checks: ClientChecks = ClientChecks(tools, rules.issuerOf(owner))

    suspend fun push(proof: ClientProof, parameters: Parameters): Outcome<Pushing, DatabaseFailure> =
        database.write(owner.id) { accepted(proof, parameters) }

    suspend fun begin(parameters: Parameters, session: Session?): Outcome<Beginning, DatabaseFailure> =
        database.write(owner.id) {
            when (val opened = opened(parameters)) {
                is Outcome.Success -> begun(opened.value, session)
                is Outcome.Failure -> refused(opened.failure)
            }
        }

    suspend fun describe(token: SecretText): Outcome<PendingAuthorization?, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(null)
        return database.write(owner.id) { Authorizations(this, owner.id).find(digest, tools.clock.now()) }
    }

    suspend fun decide(
        session: Session,
        token: SecretText,
        isAllowed: Boolean,
        origin: Origin,
    ): Outcome<Decision, DatabaseFailure> = settled(token) { pending ->
        val at = tools.clock.now()
        val approvals = approvalsOf(pending)
        val need = approvals.needOf(session, at)
        val isGiven = need == Need.Consent && isAllowed
        if (isGiven) {
            approvals.allow(session, at)
            record(client = pending.client.id, session = session, origin = origin)
        }
        val left = need.takeUnless { isGiven }
        left?.let { found -> Decision.Needed(found) } ?: Decision.Redirected(approvals.approve(session, at))
    }

    suspend fun cancel(token: SecretText): Outcome<Decision, DatabaseFailure> = settled(token) { pending ->
        Decision.Redirected(approvalsOf(pending).refuse(OAuthErrorCode.AccessDenied))
    }

    private suspend fun settled(
        token: SecretText,
        decide: suspend Transaction.(PendingAuthorization) -> Decision,
    ): Outcome<Decision, DatabaseFailure> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(Decision.Unknown)
        return database.write(owner.id) { decided(digest, decide) }
    }

    private suspend fun Transaction.decided(
        digest: ByteString,
        decide: suspend Transaction.(PendingAuthorization) -> Decision,
    ): Decision {
        val authorizations = Authorizations(this, owner.id)
        val pending = authorizations.find(digest, tools.clock.now()) ?: return Decision.Unknown
        val decision = decide(pending)
        if (decision is Decision.Redirected) authorizations.remove(digest)
        return decision
    }

    private suspend fun Transaction.accepted(proof: ClientProof, parameters: Parameters): Pushing {
        val client = checks.authenticate(transaction = this, tenant = owner.id, proof = proof)
            ?: return Pushing.Refused(OAuthFault.refusedClient)
        return when (val read = AuthorizationReader(client).read(parameters, isPushed = true)) {
            is Outcome.Success -> {
                val at = tools.clock.now()
                val pending = PendingAuthorization(client = client, request = read.value, createdAt = at)
                Pushing.Accepted(stored(pending, isPushed = true), rules.pushed)
            }

            is Outcome.Failure -> {
                Pushing.Refused(read.failure.error)
            }
        }
    }

    private suspend fun Transaction.record(client: String, session: Session, origin: Origin) {
        val step = guard.step(transaction = this, tenant = owner.id, account = "${session.account}", origin = origin)
        val records = Records(transaction = this, tools = tools, step = step)
        records.audit(
            action = APPROVED,
            outcome = "allowed",
            account = session.account,
            details = mapOf("client" to client),
        )
    }

    private suspend fun Transaction.begun(pending: PendingAuthorization, session: Session?): Beginning {
        val isSilent = Prompts.NONE in pending.request.prompts
        if (isSilent) return Beginning.Redirected(silent(pending, session))
        return Beginning.Redirected(rules.loginPageOf(owner, stored(pending, isPushed = false)))
    }

    private suspend fun Transaction.silent(pending: PendingAuthorization, session: Session?): String {
        val approvals = approvalsOf(pending)
        val known = session ?: return approvals.refuse(OAuthErrorCode.LoginRequired)
        return silent(approvals, known, tools.clock.now())
    }

    private suspend fun silent(approvals: Approvals, session: Session, at: Instant): String {
        val need = approvals.needOf(session, at) ?: return approvals.approve(session, at)
        return approvals.refuse(need.error)
    }

    private suspend fun Transaction.opened(
        parameters: Parameters,
    ): Outcome<PendingAuthorization, AuthorizationRefusal> {
        val at = tools.clock.now()
        val client = parameters["client_id"]?.let { id -> Clients(this, owner.id).find(id) }
            ?: return Outcome.Failure(AuthorizationRefusal(unknownClient))
        val request = requestOf(parameters, client)
        return request.map { found -> PendingAuthorization(client = client, request = found, createdAt = at) }
    }

    private suspend fun Transaction.requestOf(
        parameters: Parameters,
        client: OAuthClient,
    ): Outcome<AuthorizationRequest, AuthorizationRefusal> {
        val pushed = parameters["request_uri"]
            ?: return AuthorizationReader(client).read(parameters, isPushed = false)
        return pushedOf(address = pushed, client = client.id)
    }

    private suspend fun Transaction.pushedOf(
        address: String,
        client: String,
    ): Outcome<AuthorizationRequest, AuthorizationRefusal> {
        val token = address.removePrefix(PUSHED)
        val digest = tools.tokens.digestOrNull(SecretText.of(token)).takeIf { address.startsWith(PUSHED) }
        val pending = digest?.let { found -> Authorizations(this, owner.id).takePushed(found, tools.clock.now()) }
        val isOwn = pending != null && pending.client.id == client
        if (!isOwn) return Outcome.Failure(AuthorizationRefusal(unknownRequest))
        return Outcome.Success(pending.request)
    }

    private fun refused(refusal: AuthorizationRefusal): Beginning {
        val answer = listOf(
            "error" to refusal.error.code.code,
            "error_description" to refusal.error.description,
            "state" to refusal.state,
            "iss" to rules.issuerOf(owner),
        )
        return refusal.redirect?.let { address -> Beginning.Redirected(Addresses.with(address, answer)) }
            ?: Beginning.Refused(refusal.error)
    }

    private suspend fun Transaction.stored(pending: PendingAuthorization, isPushed: Boolean): SecretText {
        val token = tools.tokens.next()
        val digest: ByteString = tools.tokens.digestOf(token)
        Authorizations(this, owner.id).add(
            pending = pending,
            digest = digest,
            isPushed = isPushed,
            lifetime = rules.pushed.takeIf { isPushed } ?: rules.pending,
        )
        return token
    }

    private fun Transaction.approvalsOf(pending: PendingAuthorization): Approvals =
        Approvals(transaction = this, tenant = owner, tools = tools, rules = rules, pending = pending)

    companion object {
        private val unknownClient: OAuthFault = OAuthFault.request("The client is unknown")
        private val unknownRequest: OAuthFault = OAuthFault.request("The request_uri is unknown or expired")

        fun addressOf(token: SecretText): String = token.reveal { text -> PUSHED + text.concatToString() }
    }
}
