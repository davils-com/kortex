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
import com.davils.kapi.runtime.server.channel.ChannelEndpoint
import com.davils.kapi.runtime.server.channel.MessageCodec
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.RouteContribution
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.application
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.server.websocket.WebSockets
import kotlinx.serialization.serializer
import com.davils.kapi.runtime.server.operation.Routes as GeneratedRoutes

private const val REFUND_PATH: String = "/refunds"
private const val ROOM_PATH: String = "/rooms"
private const val LIST_PATH: String = "/payments"
private const val LIST: String = "listPayments"
private const val REPORTS: String = "reports"
private const val REFUND: String = "refund"
private const val ROOM: String = "room"
private const val FRAME_BYTES: Long = 1_024
private const val QUEUED_FRAMES: Int = 16

private val codec: MessageCodec<String> = MessageCodec(serializer<String>())

private val generated: GeneratedRoutes = object : GeneratedRoutes {
    override val operations: List<Operation> =
        listOf(Operation(name = LIST, method = "GET", path = LIST_PATH) { reply(200) })

    override val channels: List<ChannelEndpoint<*, *>> =
        listOf(ChannelEndpoint(name = ROOM, path = ROOM_PATH, receive = codec, send = codec) { })
}

private val refunds: Route.() -> Unit = { post(REFUND_PATH) { call.respondText("refunded") } }

private val sockets: Route.() -> Unit = {
    application.install(WebSockets) {
        maxFrameSize = FRAME_BYTES
        channels {
            incoming = bounded(capacity = QUEUED_FRAMES)
            outgoing = bounded(capacity = QUEUED_FRAMES)
        }
    }
}

private fun ApplicationTestBuilder.serve(guard: OperationGuard?, vararg contributions: RouteContribution) {
    application {
        install(Kapi)
        intercept(ApplicationCallPipeline.Call) { withPrincipal(principal(REPORTS)) { proceed() } }
        val root = routing { }
        contributions.forEach { contribution -> root.contributed(contribution, listOfNotNull(guard)) }
    }
}

private suspend fun ApplicationTestBuilder.statusesOf(): List<HttpStatusCode> =
    listOf(client.get(LIST_PATH).status, client.post(REFUND_PATH).status, client.get(ROOM_PATH).status)

class MountingTest : FunSpec({
    val exposures = setOf(Exposure.Mesh)

    context("the routes of a contribution") {
        test("are refused without a name and channels by their name when a guard opens only operations") {
            testApplication {
                val asked = mutableListOf<String?>()
                val guard = OperationGuard { operation, caller ->
                    asked += operation
                    operation == LIST && caller?.id == REPORTS
                }
                serve(
                    guard,
                    RouteContribution(exposures, mount = refunds),
                    RouteContribution(exposures, listOf(generated), mount = sockets),
                )
                statusesOf() shouldBe listOf(HttpStatusCode.OK, HttpStatusCode.Forbidden, HttpStatusCode.Forbidden)
                asked shouldBe listOf(null, ROOM)
            }
        }

        test("are open under the name a guard allows, the handshake of a channel included") {
            testApplication {
                serve(
                    OperationGuard { operation, _ -> operation == REFUND || operation == ROOM },
                    RouteContribution(exposures, operation = REFUND, mount = refunds),
                    RouteContribution(exposures, listOf(generated), mount = sockets),
                )
                statusesOf() shouldBe listOf(HttpStatusCode.OK, HttpStatusCode.OK, HttpStatusCode.UpgradeRequired)
            }
        }

        test("are refused when a guard fails and open without a guard") {
            testApplication {
                serve(OperationGuard { _, _ -> error("broken") }, RouteContribution(exposures, mount = refunds))
                client.post(REFUND_PATH).status shouldBe HttpStatusCode.Forbidden
            }
            testApplication {
                serve(null, RouteContribution(exposures, mount = refunds))
                client.post(REFUND_PATH).status shouldBe HttpStatusCode.OK
            }
        }

        test("never carry a blank name") {
            shouldThrow<IllegalArgumentException> { RouteContribution(exposures, operation = " ") }
        }
    }
})
