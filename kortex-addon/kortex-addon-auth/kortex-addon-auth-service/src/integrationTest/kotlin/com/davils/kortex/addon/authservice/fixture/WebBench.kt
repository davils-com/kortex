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

import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.operation
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.Catalog
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.tenant.NewTenant
import com.davils.kortex.addon.authservice.internal.tenant.Tenants
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleRule
import com.davils.kortex.addon.authservice.internal.web.AccessAuthorizer
import com.davils.kortex.addon.authservice.internal.web.Endpoints
import com.davils.kortex.addon.authservice.internal.web.Networks
import com.davils.kortex.addon.authservice.internal.web.SessionAuthorizer
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.JwtClaimsBuilder
import com.davils.krypt.jose.jwt.jwtClaims
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.http.URLProtocol
import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class WebBench private constructor(
    val accounts: LoginBench,
    private val client: HttpClient,
    private val desk: FrontDesk,
    private val storage: AuthDatabase,
) {
    val outside: HttpClient = client.config {
        install("outside") {
            requestPipeline.intercept(HttpRequestPipeline.State) {
                context.url.protocol = URLProtocol.HTTP
                context.url.host = "localhost"
                context.url.port = 0
            }
        }
    }

    fun browser(slug: String = "t-${accounts.tenantId}", origin: String? = SoftKey.ORIGIN): Browser =
        Browser(client = client, slug = slug, origin = origin)

    fun app(client: OAuthClient, slug: String = "t-${accounts.tenantId}"): App =
        App(http = this.client, slug = slug, client = client)

    suspend fun register(client: OAuthClient): App {
        accounts.within { Clients(this, accounts.tenantId).put(client, accounts.clock.now()) }
        return app(client)
    }

    suspend fun secret(client: OAuthClient): String {
        val secret = accounts.tools.tokens.next()
        val digest = checkNotNull(accounts.tools.tokens.digestOrNull(secret))
        val at = accounts.clock.now()
        accounts.within {
            Clients(this, accounts.tenantId).addSecret(client = client.id, digest = digest, at = at, retiresAt = at)
        }
        return secret.reveal { text -> text.concatToString() }
    }

    suspend fun basic(client: OAuthClient): String = App.basicOf(id = client.id, secret = secret(client))

    suspend fun tenant(slug: String): String {
        val added = NewTenant(id = Uuid.random(), slug = slug, name = slug)
        val outcome = accounts.tenants.across { Tenants(this).add(added, accounts.clock.now()) }
        outcome.orThrow()
        return slug
    }

    suspend fun administrator(): Browser {
        accounts.within { check(Catalog(this).declare(AdminPermissions.OWNER, AdminPermissions.catalog, at())) }
        accounts.authenticator(accounts.account())
        val browser = strong(LoginBench.NAME)
        val code = desk.code.reveal { text -> text.concatToString() }
        check(browser.post("admin/ownership", sent(CODE to code)).status == DONE)
        return browser
    }

    suspend fun strong(name: String): Browser {
        val browser = browser()
        val needed = browser.post(LOGINS, credentials(name = name))
        accounts.clock.advance(1.minutes)
        val form = sent(ATTEMPT to needed.text(ATTEMPT), "method" to "totp", CODE to accounts.code())
        browser.post(FACTOR, form).shouldBeSignedIn()
        return browser
    }

    suspend fun sign(type: String, configure: JwtClaimsBuilder.() -> Unit): String {
        val chain = checkNotNull(desk.keys.of(accounts.tenantId).getOrNull())
        val signer = chain.signerAt(at())
        return Jwt(accounts.tools.crypto).sign(
            claims = jwtClaims(configure),
            key = signer.key,
            algorithm = signer.algorithm,
            type = type,
        )
    }

    private fun at(): Instant = accounts.clock.now()

    suspend fun overload() {
        desk.tools = LoginBench.toolsOf(ring = ringOf("k1"), clock = accounts.clock, parallel = 1, waiting = -1)
    }

    fun throttle(network: ThrottleRule) {
        desk.login = LoginRules(party = desk.login.party, network = network)
    }

    fun keepUsers() {
        desk.isLeavingAllowed = false
    }

    fun revoke(table: String) {
        storage.revoke(table)
    }

    companion object {
        suspend fun serve(
            login: LoginRules = rulesOf(),
            registration: RegistrationRules = RegistrationRules(),
            block: suspend (WebBench) -> Unit,
        ) {
            val storage = AuthDatabase(Servers.shared())
            storage.migrated { database ->
                val bench = LoginBench.of(database)
                val desk = FrontDesk(bench = bench, login = login, registration = registration)
                testApplication {
                    application {
                        install(Kapi) {
                            authorizer(SessionAuthorizer.SCHEME, SessionAuthorizer(desk::desks))
                            authorizer(AccessAuthorizer.SCHEME, AccessAuthorizer(desk::desks))
                        }
                        val networks = Networks(emptyList())
                        val routes = listOf(
                            Endpoints.of(desk::desks, networks),
                            Endpoints.oauth(desk::desks, networks),
                            Endpoints.administration(desk::desks, networks),
                        ).flatten()
                        routing { routes.flatMap { found -> found.operations }.forEach { found -> operation(found) } }
                    }
                    val client = createClient { followRedirects = false }
                    block(WebBench(accounts = bench, client = client, desk = desk, storage = storage))
                }
            }
        }
    }
}
