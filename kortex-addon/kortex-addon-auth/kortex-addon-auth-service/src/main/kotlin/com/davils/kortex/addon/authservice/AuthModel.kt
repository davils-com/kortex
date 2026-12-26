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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.agents
import com.davils.kortex.addon.authservice.internal.configuration.between
import com.davils.kortex.addon.authservice.internal.configuration.checked
import com.davils.kortex.addon.authservice.internal.configuration.clients
import com.davils.kortex.addon.authservice.internal.configuration.file
import com.davils.kortex.addon.authservice.internal.configuration.networks
import com.davils.kortex.addon.authservice.internal.configuration.path
import com.davils.kortex.addon.authservice.internal.configuration.shown
import com.davils.kortex.addon.authservice.internal.configuration.tenants
import com.davils.kortex.addon.postgres.MigrationMode
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsRotation
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

/**
 * The section `auth` of a service: whose users it knows, how they register and log in, and where its keys are.
 *
 * ```yaml
 * auth:
 *   party: { id: example.org, name: Example, origins: [ "https://login.example.org" ] }
 *   tenants: { acme: Acme }
 *   registration:
 *     mode: Open
 *     fields: [ { name: company, required: true } ]
 *   login: { requireSecondFactor: true }
 *   clients:
 *     acme: [ { id: shop, name: The shop, redirects: [ "https://shop.example.org/callback" ], trusted: true } ]
 *   mail:
 *     host: smtp.example.org
 *     sender: login@example.org
 *     links:
 *       verify: "https://login.example.org/verify?tenant={tenant}#{token}"
 *       reset: "https://login.example.org/reset?tenant={tenant}#{token}"
 *       invite: "https://login.example.org/join?tenant={tenant}#{token}"
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property party who the users log in to.
 * @property registration how accounts come to be.
 * @property passwords what a password has to be.
 * @property login how a login works.
 * @property throttle how fast somebody may try passwords and codes.
 * @property tokens the tokens the applications and the agents get.
 * @property administration who administers the tenants and where.
 * @property mail the server that sends the mails; none if the application brings a [MessageSender].
 * @property keysFile the name of a file of the directory `--secrets` with the keys that protect the passwords and the
 * personal data, a line `<id> <32 bytes in base64url>` each and the newest first. It is read again while the service
 * runs. A key that is removed makes everything it protects useless.
 * @property indexFile the name of a file of the same form with the one key that finds a unique value again; it cannot
 * be changed later.
 * @property knownPasswords a file of the addon `FileSystem` with passwords nobody may use, one a line, such as
 * `lists://known.txt`.
 * @property migration whether the start brings the tables to the version the addon needs or only checks it.
 * @property rotationInterval how often the keys and the certificates are read again.
 * @param knownTenants the tenants the start creates if they are missing.
 * @param knownClients the applications of these tenants, which the start creates or changes.
 * @param knownAgents the agents that call other agents for the users of every tenant.
 * @param trustedProxies the networks of the load balancers in front of the service.
 * @since 1.0.0
 */
@Serializable
public class AuthModel(
    public val party: AuthPartyModel = AuthPartyModel(),
    public val registration: AuthRegistrationModel = AuthRegistrationModel(),
    public val passwords: PasswordRules = PasswordRules(),
    public val login: AuthLoginModel = AuthLoginModel(),
    public val throttle: AuthThrottleModel = AuthThrottleModel(),
    public val tokens: AuthTokenModel = AuthTokenModel(),
    public val administration: AuthAdministrationModel = AuthAdministrationModel(),
    public val mail: AuthMailModel? = null,
    public val keysFile: String = "auth/keys",
    public val indexFile: String = "auth/index",
    public val knownPasswords: String? = null,
    public val migration: MigrationMode = MigrationMode.Migrate,
    @Serializable(with = DurationText::class)
    public val rotationInterval: Duration = TlsRotation.DEFAULT_INTERVAL,
    @SerialName("tenants")
    private val knownTenants: Map<String, String> = emptyMap(),
    @SerialName("clients")
    private val knownClients: Map<String, List<OAuthClient>> = emptyMap(),
    @SerialName("agents")
    private val knownAgents: List<AuthAgent> = emptyList(),
    @SerialName("proxies")
    private val trustedProxies: List<String> = emptyList(),
) : Validatable {
    /**
     * The tenants the start creates if they are missing: the name in every path, such as `acme`, and the name a user
     * sees. A tenant that is removed here stays.
     *
     * @since 1.0.0
     */
    @Transient
    public val tenants: Map<String, String> = knownTenants.immutableMap()

    /**
     * The applications of [tenants], by the name of the tenant. The start creates them and brings the ones that are
     * there to what is said here; an application that is removed here stays.
     *
     * @since 1.0.0
     */
    @Transient
    public val clients: Map<String, List<OAuthClient>> = knownClients.immutableMap()

    /**
     * The agents that call other agents for the users of every tenant, or for themselves.
     *
     * @since 1.0.0
     */
    @Transient
    public val agents: List<AuthAgent> = knownAgents.immutableList()

    /**
     * The networks of the load balancers in front of the service, such as `10.0.0.0/8`. Only what they say in
     * `X-Forwarded-For` counts as the address of a user.
     *
     * @since 1.0.0
     */
    @Transient
    public val proxies: List<String> = trustedProxies.immutableList()

    private val facts: List<Any?>
        get() = listOf(
            party,
            registration,
            passwords,
            login,
            throttle,
            tokens,
            administration,
            mail,
            keysFile,
            indexFile,
            knownPasswords,
            migration,
            rotationInterval,
            knownTenants,
            knownClients,
            knownAgents,
            trustedProxies,
        )

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        checked(::party, party)
        checked(::registration, registration)
        checked(::passwords, passwords)
        checked(::login, login)
        checked(::throttle, throttle)
        checked(::tokens, tokens)
        checked(::administration, administration)
        mail?.let { found -> checked(::mail, found) }
        between(property = ::rotationInterval, duration = rotationInterval, range = Limits.rotations)
        file(::keysFile, keysFile)
        file(::indexFile, indexFile)
        path(::knownPasswords, knownPasswords)
        tenants(::tenants, tenants)
        clients(property = ::clients, clients = clients, tenants = tenants.keys)
        agents(::agents, agents)
        networks(::proxies, proxies)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthModel(party=$party, registration=$registration, passwords=$passwords, login=$login, " +
            "throttle=$throttle, tokens=$tokens, administration=$administration, mail=${mail ?: "none"}, " +
            "keysFile=${shown(keysFile)}, indexFile=${shown(indexFile)}, " +
            "knownPasswords=${shown(knownPasswords)}, migration=$migration, " +
            "rotationInterval=$rotationInterval, tenants=$tenants, " +
            "clients=$clients, agents=$agents, proxies=${shown(proxies)})"
}
