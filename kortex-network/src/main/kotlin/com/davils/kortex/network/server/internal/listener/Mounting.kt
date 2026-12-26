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

import com.davils.kapi.runtime.server.channel
import com.davils.kapi.runtime.server.operation
import com.davils.kapi.runtime.server.operation.SchemeUse
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.currentPeer
import com.davils.kortex.network.server.internal.admission.isPermittedBy
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingNode

internal fun RoutingNode.contributed(contribution: RouteContribution, guards: List<OperationGuard>) {
    val written = asPeer()
    contribution.mount(written.guarded(contribution.operation, guards))
    val operations = contribution.generated.flatMap { routes -> routes.operations }
    operations.forEach { operation -> servedTo(operation.security).operation(operation) }
    val channels = contribution.generated.flatMap { routes -> routes.channels }
    channels.forEach { endpoint ->
        val served = servedTo(endpoint.security)
        served.guarded(endpoint.name, guards).channel(endpoint)
    }
}

private fun RoutingNode.servedTo(security: List<List<SchemeUse>>): RoutingNode {
    if (security.isNotEmpty()) return this
    return asPeer()
}

private fun RoutingNode.asPeer(): RoutingNode {
    val served = createChild(GuardedSelector())
    served.intercept(ApplicationCallPipeline.Setup) {
        val peer = currentPeer()
        if (peer == null) proceed()
        if (peer != null) withPrincipal(peer) { proceed() }
    }
    return served
}

private fun RoutingNode.guarded(operation: String?, guards: List<OperationGuard>): Route {
    if (guards.isEmpty()) return this
    val guarded = createChild(GuardedSelector())
    guarded.intercept(ApplicationCallPipeline.Plugins) {
        val isPermitted = isPermittedBy(guards = guards, operation = operation, caller = currentPeer())
        if (!isPermitted) {
            call.respond(HttpStatusCode.Forbidden)
            finish()
        }
    }
    return guarded
}
