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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.client.call.CredentialPlacement
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.SecurityUse
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.server.operation.CredentialSource
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.Routes
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kapi.runtime.server.reply.Reply
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kortex.addon.authguard.AuthGuard
import com.davils.kortex.addon.authguard.AuthGuardSession
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.currentPeer
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.davils.kortex.network.server.Routes as RoutePoint

internal const val WHO: String = "/who"
internal const val ORDER: String = "/order"
internal const val CANCEL: String = "/cancel"
internal const val PASSED: String = "/passed"
internal const val NOTHING: String = "none"

internal class AgentRoutes(private val guard: suspend () -> AuthGuardSession) : Routes {
    override val operations: List<Operation> = listOf(
        operation(name = "who", path = WHO, demanded = emptySet()) { answered(who()) },
        operation(name = "order", path = ORDER, demanded = setOf("orders.read")) { answered(who()) },
        operation(name = "cancel", path = CANCEL, demanded = setOf("orders.cancel")) { answered(who()) },
        operation(name = "passed", path = PASSED, demanded = emptySet()) { passed() },
    )

    private fun operation(name: String, path: String, demanded: Set<String>, handler: suspend () -> Reply): Operation {
        val use = SchemeUse(scheme = "auth", source = CredentialSource.Bearer, scopes = demanded)
        return Operation(name = name, method = "GET", path = path, security = listOf(listOf(use))) { handler() }
    }

    private suspend fun who(): JsonObject {
        val caller = checkNotNull(guard().caller())
        val told = mapOf(
            "subject" to caller.subject,
            "tenant" to caller.tenant,
            "client" to caller.client,
            "isUser" to "${caller.isUser}",
            "assurance" to caller.assurance?.name.orEmpty(),
            "agents" to caller.agents.joinToString(),
            "peer" to (currentPeer()?.id ?: NOTHING),
        )
        return JsonObject(told.mapValues { (_, value) -> JsonPrimitive(value) })
    }

    private suspend fun passed(): Reply {
        val call = apiCall(operation = "who", method = "GET") {
            path(WHO)
            security(listOf(SecurityUse("auth", CredentialPlacement.Bearer)))
        }
        val payment = guard().api(PAYMENT)
        val exchange = payment.execute(call)
        val answered = exchange as? Exchange.Answered
        val content = answered?.run { content.decodeToString() } ?: "{}"
        return reply(answered?.status ?: UNAVAILABLE) {
            json(JsonObject.serializer(), Json.decodeFromString(JsonObject.serializer(), content))
        }
    }

    private fun answered(told: JsonObject): Reply = reply(OK) { json(JsonObject.serializer(), told) }
}

internal fun agentRoutes(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.agent") {
    val guard = requires(AuthGuard)
    val routes = AgentRoutes { guard.get() }
    extend(RoutePoint, RouteContribution(setOf(Exposure.Public, Exposure.Mesh), listOf(routes)))
    start { WHO }
}
