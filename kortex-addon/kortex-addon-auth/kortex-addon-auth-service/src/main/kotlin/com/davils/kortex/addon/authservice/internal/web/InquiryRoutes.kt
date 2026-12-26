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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.operation.Routes
import com.davils.kapi.runtime.server.reply.Reply
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.request.Request
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthError
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.network.server.currentPeer
import kotlinx.coroutines.withContext

internal class InquiryRoutes(
    generated: Routes,
    private val desks: suspend () -> Desks,
    networks: Networks,
) : Routes {
    private val origins: Origins = Origins(networks)

    override val operations: List<Operation> = generated.operations.map { operation ->
        Operation(
            name = operation.name,
            method = operation.method,
            path = operation.path,
            security = operation.security,
            isDelivery = operation.isDelivery,
            rateLimit = operation.rateLimit,
            criticality = operation.criticality,
            isStreaming = operation.isStreaming,
            handler = { request -> inquired(operation, request) },
        )
    }

    private suspend fun inquired(operation: Operation, request: Request): Reply {
        val opened = desks()
        val inquiry = Inquiry(
            desk = opened.open(request.tenant),
            origin = origins.of(request),
            query = Parameters(request.query),
            authorization = request.headers.all("Authorization").singleOrNull(),
            session = Cookies.read(request.headers.all("Cookie"), Cookies.SESSION),
            peer = currentPeer()?.id,
        )
        val reply = withContext(inquiry) { operation.handler(request) }
        val isUnread = reply.status == BAD_REQUEST && !inquiry.isRead
        val answered = reply.takeUnless { isUnread } ?: malformed
        val caching = published.takeIf { operation.name in public && reply.status == OK } ?: notStored
        val headers = answered.headers + listOfNotNull(caching, shared.takeIf { operation.name in open })
        return Reply(status = answered.status, headers = headers, body = answered.body)
    }

    private companion object {
        private const val OK: Int = 200
        private const val BAD_REQUEST: Int = 400
        private val public: Set<String> = setOf("describeProvider", "describeServer", "listKeys")
        private val open: Set<String> = public + setOf("issueToken", "revokeToken")
        private val published: Pair<String, String> = "Cache-Control" to "public, max-age=300"
        private val notStored: Pair<String, String> = "Cache-Control" to "no-store"
        private val shared: Pair<String, String> = "Access-Control-Allow-Origin" to "*"
        private val malformed: Reply = reply(BAD_REQUEST) {
            val fault = OAuthFault.request("A parameter is missing, given twice or malformed")
            json(OAuthError.serializer(), Verdicts.errorOf(fault))
        }
    }
}
