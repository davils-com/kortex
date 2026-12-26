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

package com.davils.kortex.testing

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.konnect.core.port.Port
import com.davils.kortex.addon.authguard.api.server.AgentsChangeRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTenantRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTokenRoutes
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.internal.IssuedTokens
import com.davils.kortex.testing.internal.IssuerService
import com.davils.kortex.testing.internal.IssuerState
import com.davils.krypt.tls.TlsContext

private const val LOOPBACK: String = "127.0.0.1"

/**
 * Starts a [TestIssuer] on the loopback interface for one test and stops it afterwards, also when [block] fails.
 *
 * The agent under test runs the addon AuthGuard as in production and finds the issuer as the target
 * [TestIssuer.NAME] of its clients:
 *
 * ```kotlin
 * withTestIssuer(tls = issuerTls) { issuer ->
 *     issuer.role("customer", permissions = setOf("payment.pay"))
 *     issuer.give(user = "ada", role = "customer")
 *     withTestService(name = "payment", configure = {
 *         kaddon {
 *             install(Clients) {
 *                 tls = agentTls
 *                 target(TestIssuer.NAME) { mesh(host = "127.0.0.1", port = Port(issuer.port)) }
 *             }
 *             install(AuthGuard) { permissions { scope("payment.pay") } }
 *             install(payment)
 *         }
 *     }) { service -> service.pay(issuer.token(user = "ada", audience = "payment")) }
 * }
 * ```
 *
 * @param R the result of the test.
 * @param tls the server side of the mesh, with an identity of the service [TestIssuer.NAME] that the agent trusts.
 * @param block the test.
 * @return what [block] returns.
 * @throws IllegalStateException when the issuer does not start.
 * @since 1.0.0
 */
public suspend fun <R> withTestIssuer(tls: TlsContext, block: suspend (TestIssuer) -> R): R {
    val state = IssuerState()
    val tokens = IssuedTokens.create(state)
    return withTestService(name = TestIssuer.NAME, configure = {
        kaddon {
            install(Server) {
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    this.tls = tls
                }
            }
            install(issuing(IssuerService(state, tokens)))
        }
    }) { service ->
        val ports = listOfNotNull(service.addon(Server)).mapNotNull(Listeners::meshPort)
        block(TestIssuer(port = ports.single(), state = state, tokens = tokens))
    }
}

private fun issuing(service: IssuerService): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.davils.kortex.test-issuer") {
        val routes = listOf(
            AgentsChangeRoutes(service),
            AgentsPermissionRoutes(service),
            AgentsTenantRoutes(service),
            AgentsTokenRoutes(service),
        )
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), routes))
        start { TestIssuer.NAME }
    }
