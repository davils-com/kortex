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

package com.davils.kortex.network.server.internal.listener

import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.PeerAttributes
import com.davils.kapi.runtime.server.operation.CredentialSource
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.request.PeerIdentity
import com.davils.kapi.runtime.server.security.Authorization
import com.davils.kapi.runtime.server.security.Authorizer
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kore.core.principal.principal
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.currentPeer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import com.davils.kapi.runtime.server.operation.Routes as GeneratedRoutes

private const val SCHEME: String = "user"
private const val PEER: String = "orders"
private const val USER: String = "ada"
private const val SECURED_PATH: String = "/secured"
private const val OPEN_PATH: String = "/open"
private const val WRITTEN_PATH: String = "/written"

private fun operationsOf(seen: MutableList<Pair<String?, String?>>): GeneratedRoutes = object : GeneratedRoutes {
    private val use = SchemeUse(scheme = SCHEME, source = CredentialSource.Bearer)

    override val operations: List<Operation> = listOf(
        Operation(name = "secured", method = "GET", path = SECURED_PATH, security = listOf(listOf(use))) {
            seen += currentPrincipal()?.id to currentPeer()?.id
            reply(200)
        },
        Operation(name = "open", method = "GET", path = OPEN_PATH) {
            seen += currentPrincipal()?.id to currentPeer()?.id
            reply(200)
        },
    )
}

private fun ApplicationTestBuilder.serve(seen: MutableList<Pair<String?, String?>>) {
    application {
        install(Kapi) { authorizer(SCHEME, Authorizer { Authorization.Granted(principal(USER)) }) }
        intercept(ApplicationCallPipeline.Setup) {
            context.attributes.put(PeerAttributes.identity, PeerIdentity(user = PEER))
        }
        identify()
        val root = routing { }
        val contribution = RouteContribution(setOf(Exposure.Ipc), listOf(operationsOf(seen))) {
            get(WRITTEN_PATH) {
                seen += currentPrincipal()?.id to currentPeer()?.id
                call.respondText("written")
            }
        }
        root.contributed(contribution, emptyList())
    }
}

class SecuredOperationTest : FunSpec({
    context("the principal of a call from a peer") {
        test("is the caller of the credential for a secured operation, and the peer stays known") {
            testApplication {
                val seen = mutableListOf<Pair<String?, String?>>()
                serve(seen)
                client.get(SECURED_PATH) { bearerAuth("token") }.status shouldBe HttpStatusCode.OK
                seen shouldBe listOf(USER to IPC_PRINCIPAL_PREFIX + PEER)
            }
        }

        test("is the peer for an operation without security and for a route of its own") {
            testApplication {
                val seen = mutableListOf<Pair<String?, String?>>()
                serve(seen)
                client.get(OPEN_PATH).status shouldBe HttpStatusCode.OK
                client.get(WRITTEN_PATH).status shouldBe HttpStatusCode.OK
                val peer = IPC_PRINCIPAL_PREFIX + PEER
                seen shouldBe listOf(peer to peer, peer to peer)
            }
        }
    }
})
