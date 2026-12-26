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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.addon.authservice.internal.message.PlainTemplate
import com.davils.kortex.addon.authservice.internal.running.Mailing
import com.davils.kortex.addon.authservice.internal.running.Tools
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.core.configuration.KeyRingRotation
import com.davils.krypt.core.SecretText
import com.davils.krypt.keyset.kms.KeyManagementService
import com.davils.krypt.primitive.Crypto

/**
 * Describes [Auth]. [AuthSection] sets the same values from the configuration.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AuthBuilder internal constructor() : ValidatingBuilder<AuthConfiguration>() {
    private var mailing: Mailing? = null

    override val subject: String get() = "auth"

    /**
     * Who the users log in to; it has to be set.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var party: AuthPartyModel = AuthPartyModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How accounts come to be.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var registration: AuthRegistrationModel = AuthRegistrationModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What a password has to be.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var passwords: PasswordRules = PasswordRules()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How a login works and how long it counts.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var login: AuthLoginModel = AuthLoginModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How fast somebody may try passwords and codes.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var throttle: AuthThrottleModel = AuthThrottleModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The tokens the applications and the agents get.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tokens: AuthTokenModel = AuthTokenModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Who administers the tenants and where.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var administration: AuthAdministrationModel = AuthAdministrationModel()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The code of the first owner, by the name of the tenant: 32 random bytes in base64url. [AuthSection] reads them
     * from the files [AuthAdministrationModel.owners] names.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var ownerCodes: Map<String, SecretText> = emptyMap()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The applications of [tenants] the start creates or changes, by the name of the tenant.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var clients: Map<String, List<OAuthClient>> = emptyMap()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The tenants the start creates if they are missing, by the name in every path.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tenants: Map<String, String> = emptyMap()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The agents that call other agents for the users of every tenant, or for themselves.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var agents: List<AuthAgent> = emptyList()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The networks of the load balancers in front of the service, whose `X-Forwarded-For` counts.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var proxies: List<String> = emptyList()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * A file of the addon `FileSystem` with passwords nobody may use, one a line.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var knownPasswords: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the start brings the tables to the version the addon needs or only checks it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var migration: MigrationMode = MigrationMode.Migrate
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What computes the hashes and encrypts the personal data.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var crypto: Crypto = Crypto()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The keys that protect the passwords and the personal data, the newest first; they have to be set.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var keys: KeyRingRotation? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The one key that finds a unique value again; it has to be set and cannot be changed later.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var index: KeyRingRotation? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What encrypts the keys that sign the tokens, such as a hardware security module; [keys] do it by default. The
     * keys that were encrypted by another one cannot be read any more.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var keyManagement: KeyManagementService? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What sends the messages to the users, unless [AuthSection] names a mail server.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var sender: MessageSender? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What the mails of the mail server say.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var template: MailTemplate = PlainTemplate
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator; `auth` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_NAME
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What messages that cannot be sent do to the service; they degrade it by default and never take it down.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Degrading
        set(value) {
            checkOpen()
            field = value
        }

    internal fun take(model: AuthModel, mailing: Mailing?) {
        party = model.party
        registration = model.registration
        passwords = model.passwords
        login = model.login
        throttle = model.throttle
        tokens = model.tokens
        administration = model.administration
        tenants = model.tenants
        clients = model.clients
        agents = model.agents
        proxies = model.proxies
        knownPasswords = model.knownPasswords
        migration = model.migration
        this.mailing = mailing
    }

    override fun assemble(): AuthConfiguration = AuthConfiguration(
        model = AuthModel(
            party = party,
            registration = registration,
            passwords = passwords,
            login = login,
            throttle = throttle,
            tokens = tokens,
            administration = administration,
            mail = mailing?.model,
            knownPasswords = knownPasswords,
            migration = migration,
            knownTenants = tenants,
            knownClients = clients,
            knownAgents = agents,
            trustedProxies = proxies,
        ),
        tools = Tools(
            crypto = crypto,
            keys = keys,
            index = index,
            mailing = mailing,
            keyManagement = keyManagement,
            ownerCodes = ownerCodes,
        ),
        sender = sender,
        template = template,
        indicator = indicator,
        impact = impact,
    )

    /**
     * The defaults of the description.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the health indicator unless told otherwise.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_NAME: String = "auth"
    }
}
