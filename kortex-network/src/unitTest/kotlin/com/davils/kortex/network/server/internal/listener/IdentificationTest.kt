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

package com.davils.kortex.network.server.internal.listener

import com.davils.kapi.runtime.server.PeerAttributes
import com.davils.kapi.runtime.server.request.PeerIdentity
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.principal.PrincipalKind
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.PeerCertificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.ktor.util.Attributes

private const val NOBODY: String = "nobody"
private const val USER: String = "orders"

private fun attributesOf(configure: Attributes.() -> Unit): Attributes {
    val attributes = Attributes()
    attributes.configure()
    return attributes
}

class IdentificationTest : FunSpec({
    context("the caller of a call") {
        test("is the service of a SPIFFE certificate, else the user of an IPC peer") {
            val pki = TestPki.create()
            val service = pki.svid(USER).certificate
            val both = attributesOf {
                put(PeerAttributes.certificates, listOf(service))
                put(PeerAttributes.identity, PeerIdentity(user = "someone"))
            }
            val caller = checkNotNull(callerOf(both))
            caller.id shouldBe pki.idOf(USER).text
            caller.kind shouldBe PrincipalKind.Service
            val local = checkNotNull(callerOf(attributesOf { put(PeerAttributes.identity, PeerIdentity(user = USER)) }))
            local.id shouldBe IPC_PRINCIPAL_PREFIX + USER
            local.kind shouldBe PrincipalKind.User
        }

        test("tells the instances of a service apart by their certificates") {
            val pki = TestPki.create()
            val serials = List(2) {
                val certificate = pki.svid(USER).certificate
                val caller = checkNotNull(
                    callerOf(attributesOf { put(PeerAttributes.certificates, listOf(certificate)) }),
                )
                caller.id shouldBe pki.idOf(USER).text
                checkNotNull(caller.attributes[PeerCertificate.SERIAL])
            }
            serials.toSet() shouldHaveSize 2
            val local = checkNotNull(callerOf(attributesOf { put(PeerAttributes.identity, PeerIdentity(user = USER)) }))
            local.attributes[PeerCertificate.SERIAL] shouldBe null
        }

        test("is nobody without a peer, for a certificate without a SPIFFE id and for a name Kore refuses") {
            callerOf(Attributes()) shouldBe null
            val pki = TestPki.create()
            val server = pki.server().certificate
            callerOf(attributesOf { put(PeerAttributes.certificates, listOf(server)) }) shouldBe null
            val refused = attributesOf { put(PeerAttributes.identity, PeerIdentity(user = " ")) }
            callerOf(refused) shouldBe null
        }

        test("runs as nobody when nothing identifies it") {
            testApplication {
                application {
                    identify()
                    routing { get("/") { call.respondText(currentPrincipal()?.id ?: NOBODY) } }
                }
                client.get("/").bodyAsText() shouldBe NOBODY
            }
        }
    }
})
