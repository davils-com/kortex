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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.mapFailure
import com.davils.kore.core.validation.validate
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kortex.addon.authservice.internal.configuration.isSlug
import com.davils.kortex.addon.authservice.internal.configuration.isTitle
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.NewTenant
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.kortex.addon.authservice.internal.tenant.TenantState
import com.davils.kortex.addon.authservice.internal.tenant.Tenants
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/**
 * The running addon [Auth].
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public class AuthSession internal constructor(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val directory: TenantDirectory,
) {
    /**
     * Creates a tenant with no user yet.
     *
     * @param slug the name in every path: at most 63 lower-case letters, digits and hyphens, no hyphen at an end.
     * @param name the name a user sees: one line of at most 200 characters.
     * @return what became of it.
     * @since 1.0.0
     */
    public suspend fun createTenant(slug: String, name: String): TenantCreation {
        val isNamed = isSlug(slug) && isTitle(name)
        if (!isNamed) return TenantCreation.Malformed
        val tenant = NewTenant(id = tools.ids.next(), slug = slug, name = name)
        val added = database.across { Tenants(this).add(tenant, tools.clock.now()) }
        return when (added) {
            is Outcome.Success -> TenantCreation.Created.takeIf { added.value } ?: TenantCreation.Taken
            is Outcome.Failure -> TenantCreation.Unavailable
        }
    }

    /**
     * Closes a tenant without losing anything of it: nobody signs in, no application and no agent gets a token, and
     * within seconds every agent refuses the tokens there are. Its audit trail tells when. A tenant that is closed
     * already stays so, also when the service starts again with a configuration that names it.
     *
     * @param tenant the name of the tenant in every path.
     * @return nothing, or why it was not done.
     * @since 1.0.0
     */
    public suspend fun suspendTenant(tenant: String): Outcome<Unit, ClientFailure> =
        moved(tenant, TenantState.Suspended)

    /**
     * Opens a tenant again that [suspendTenant] closed. The users go on with the sessions they had, as far as these
     * still last; an application needs a new access token, and one of the first ten seconds after the tenant was closed
     * counts for nobody.
     *
     * @param tenant the name of the tenant in every path.
     * @return nothing, or why it was not done.
     * @since 1.0.0
     */
    public suspend fun resumeTenant(tenant: String): Outcome<Unit, ClientFailure> = moved(tenant, TenantState.Active)

    /**
     * Makes a code that gives the user who sends it the role `platform.owner`, once and within seven days. It is shown
     * only here, and whoever has it owns the tenant.
     *
     * @param tenant the name of the tenant in every path.
     * @return the code, or why there is none.
     * @since 1.0.0
     */
    public suspend fun issueOwnerCode(tenant: String): Outcome<SecretText, ClientFailure> = changed(tenant) { owner ->
        val at = tools.clock.now()
        val code = tools.tokens.next()
        val digest = tools.tokens.digestOf(code)
        val ticket = Ticket(purpose = TicketPurpose.Owner, account = null, subject = null)
        Tickets(this, owner).issue(ticket = ticket, digest = digest, at = at, expiresAt = at + ownership)
        Outcome.Success(code)
    }

    /**
     * Creates an application of a tenant, or brings the one with the same id to [client].
     *
     * @param tenant the name of the tenant in every path.
     * @param client what the application may do.
     * @return nothing, or why it was not done.
     * @since 1.0.0
     */
    public suspend fun putClient(tenant: String, client: OAuthClient): Outcome<Unit, ClientFailure> {
        if (!client.validate("client").isValid) return Outcome.Failure(ClientFailure.Malformed)
        return changed(tenant) { owner ->
            Clients(this, owner).put(client, tools.clock.now())
            Outcome.Success(Unit)
        }
    }

    /**
     * Makes a new secret for an application with [ClientAuthentication.Secret]. It is shown only here, because the
     * service keeps its hash. The secrets it had before work for another day, so that the application can change over.
     *
     * @param tenant the name of the tenant in every path.
     * @param client the id of the application.
     * @return the secret, or why there is none.
     * @since 1.0.0
     */
    public suspend fun issueClientSecret(tenant: String, client: String): Outcome<SecretText, ClientFailure> =
        changed(tenant) { owner ->
            val at = tools.clock.now()
            val clients = Clients(this, owner)
            val known = clients.find(client)
            val isSecret = known?.authentication == ClientAuthentication.Secret
            val secret = tools.tokens.next().takeIf { isSecret }
            val digest = secret?.let { made -> tools.tokens.digestOrNull(made) }
            if (digest != null) {
                clients.addSecret(client = client, digest = digest, at = at, retiresAt = at + changeover)
            }
            val refused = ClientFailure.UnknownClient.takeIf { known == null } ?: ClientFailure.Malformed
            secret?.let { made -> Outcome.Success(made) } ?: Outcome.Failure(refused)
        }

    /**
     * Shows that it is the session, nothing of the tenants.
     *
     * @return the session as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthSession"

    private suspend fun moved(tenant: String, state: TenantState): Outcome<Unit, ClientFailure> {
        val moved = changed(tenant) { owner ->
            val entry = AuditEntry(action = state.action, outcome = "changed", account = null, network = null)
            Tenants(this).changeState(owner, state)
            Audit(transaction = this, tenant = owner, ids = tools.ids).add(entry, tools.clock.now())
            Outcome.Success(Unit)
        }
        directory.forget(tenant)
        return moved
    }

    private suspend fun <T> changed(
        tenant: String,
        change: suspend Transaction.(Uuid) -> Outcome<T, ClientFailure>,
    ): Outcome<T, ClientFailure> {
        val found = database.across { Tenants(this).idOf(tenant) }.mapFailure { ClientFailure.Unavailable }
        return found.flatMap { known ->
            known?.let { owner -> written(owner, change) } ?: Outcome.Failure(ClientFailure.UnknownTenant)
        }
    }

    private suspend fun <T> written(
        owner: Uuid,
        change: suspend Transaction.(Uuid) -> Outcome<T, ClientFailure>,
    ): Outcome<T, ClientFailure> {
        val written = database.write(owner) { change(owner) }
        return written.mapFailure { ClientFailure.Unavailable }.flatMap { outcome -> outcome }
    }

    private companion object {
        private val changeover: Duration = 1.days
        private val ownership: Duration = 7.days
    }
}
