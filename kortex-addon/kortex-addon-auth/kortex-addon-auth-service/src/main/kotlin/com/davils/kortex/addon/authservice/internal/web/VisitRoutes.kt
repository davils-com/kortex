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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.api.model.AuthError
import kotlinx.coroutines.withContext

internal class VisitRoutes(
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
            handler = { request -> visited(operation, request) },
        )
    }

    private suspend fun visited(operation: Operation, request: Request): Reply {
        val opened = desks()
        val desk = opened.open(request.tenant)
        val isForeign = desk.getOrNull()?.let { found -> isForeign(request, found) } ?: false
        if (isForeign) return refused()
        val visit = Visit(desk = desk, origin = origins.of(request), at = opened.clock.now())
        val reply = withContext(visit) { operation.handler(request) }
        val cookies = visit.cookies.map { cookie -> "Set-Cookie" to cookie }
        return Reply(status = reply.status, headers = reply.headers + cookies + notStored, body = reply.body)
    }

    private fun isForeign(request: Request, desk: Desk): Boolean {
        val isChange = request.method !in reading
        val origin = request.headers.all("Origin").singleOrNull()
        return isChange && !isExplicit(request) && origin !in desk.rules.login.party.origins
    }

    private fun isExplicit(request: Request): Boolean {
        val session = Cookies.read(request.headers.all("Cookie"), Cookies.SESSION)
        return session == null && request.headers.all("Authorization").isNotEmpty()
    }

    private fun refused(): Reply = reply(FORBIDDEN) {
        header(name = notStored.first, value = notStored.second)
        json(AuthError.serializer(), Refusal.foreign.error)
    }

    private companion object {
        private const val FORBIDDEN: Int = 403
        private val reading: Set<String> = setOf("GET", "HEAD")
        private val notStored: Pair<String, String> = "Cache-Control" to "no-store"
    }
}
