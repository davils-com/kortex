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

import com.davils.kortex.addon.authservice.AuthAdministrationModel
import com.davils.kortex.addon.authservice.AuthAgent
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.Exposure
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

internal class Site private constructor(
    val auth: AuthService,
    val database: AuthDatabase,
    val browser: Browser,
    val app: App,
    val orders: Agent,
    val pki: TestPki,
    val post: Post,
) {
    suspend fun token(vararg changed: Pair<String, String?>): String =
        app.tokensFor(browser, "audience" to ORDERS, *changed).text(ACCESS)

    companion object {
        suspend fun open(block: suspend (Site) -> Unit) {
            val pki = TestPki.create()
            val model = AuthModel(
                party = AuthService.party,
                knownTenants = mapOf(AuthService.TENANT to "Acme"),
                knownClients = mapOf(AuthService.TENANT to listOf(shop())),
                administration = AuthAdministrationModel(
                    allowedExposures = setOf(Exposure.Public),
                    ownerCodes = mapOf(AuthService.TENANT to AuthService.OWNER),
                ),
                knownAgents = listOf(
                    AuthAgent(peer = pki.idOf(ORDERS).text, audience = ORDERS, allowedTargets = setOf(PAYMENT)),
                ),
            )
            val post = Post()
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(model = model, database = database, pki = pki, configure = { sender = post }) { auth ->
                val known = mapOf(AuthService.NAME to auth.meshPort)
                Agent.serve(name = PAYMENT, pki = pki, others = known) { payment ->
                    Agent.serve(name = ORDERS, pki = pki, others = known + (PAYMENT to payment.meshPort)) { orders ->
                        val site = Site(
                            auth = auth,
                            database = database,
                            browser = auth.signedUp(post),
                            app = auth.app(shop()),
                            orders = orders,
                            pki = pki,
                            post = post,
                        )
                        eventually(10.seconds) { orders.get(path = WHO, token = site.token()).status shouldBe OK }
                        block(site)
                    }
                }
            }
        }
    }
}
