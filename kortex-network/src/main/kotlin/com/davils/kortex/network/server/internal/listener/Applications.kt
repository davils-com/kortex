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

@file:OptIn(DavilsExperimental::class)

package com.davils.kortex.network.server.internal.listener

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.ServerSettingsBuilder
import com.davils.kapi.runtime.server.ipc.IpcPeers
import com.davils.kapi.runtime.server.tls.TlsPeers
import com.davils.kollect.core.meter.ExplicitBounds
import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.internal.failure.EngineLog
import com.davils.kortex.network.server.internal.failure.FailureSignals
import com.davils.kortex.network.server.internal.failure.FailureTracer
import com.davils.kortex.network.server.internal.failure.contain
import com.davils.kortex.network.server.internal.tls.TlsSessionKey
import com.davils.kortex.network.server.internal.tls.TlsSessions
import io.ktor.server.application.Application
import io.ktor.server.application.ServerConfig
import io.ktor.server.application.install
import io.ktor.server.application.serverConfig
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.routing.routing

private const val EXPOSURE: String = "exposure"

private val LATENCY_BOUNDS: ExplicitBounds =
    ExplicitBounds.of(0.001, 0.0025, 0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0, 30.0)

internal fun configOf(context: AddonContext, serving: Serving): ServerConfig {
    val signals = FailureSignals(exposure = serving.exposure, events = context.events, meters = context.meters)
    val environment = applicationEnvironment { log = EngineLog(signals) }
    return serverConfig(environment) {
        parentCoroutineContext = context.scope.coroutineContext
        developmentMode = false
        watchPaths = emptyList()
        module {
            contain(signals)
            serve(serving, context)
        }
    }
}

private fun Application.serve(serving: Serving, context: AddonContext) {
    if (serving.exposure != Exposure.Ipc) follow()
    admit(serving.gate)
    limitBody(serving.bodyTimeout, context.timeSource)
    propagate(
        isDeadlineHonored = serving.exposure != Exposure.Public,
        minimumDeadline = serving.minimumDeadline,
        timeSource = context.timeSource,
    )
    if (serving.exposure == Exposure.Ipc) addressed(context.host.name)
    if (serving.isSecure) secure()
    if (serving.exposure == Exposure.Ipc) install(IpcPeers)
    install(Kapi) {
        observe(context, serving.exposure)
        admission(serving.admission)
        entropy = context.entropy
        serving.credentials.forEach { contribution -> authorizer(contribution.scheme, contribution.authorizer) }
    }
    if (serving.isSecure) expire(context.clock)
    if (serving.exposure == Exposure.Mesh || serving.exposure == Exposure.Ipc) identify()
    if (serving.authorizers.isNotEmpty()) authorize(serving.authorizers)
    val exposed = serving.routes.filter { route -> serving.exposure in route.exposures }
    val root = routing { }
    exposed.forEach { contribution -> root.contributed(contribution, serving.guards) }
}

private fun ServerSettingsBuilder.observe(context: AddonContext, exposure: Exposure) {
    telemetry {
        meters(context.meters)
        events(context.events)
        tracer = FailureTracer(context.tracer)
        attribute(name = EXPOSURE, value = exposure.name.lowercase())
        durationBounds(LATENCY_BOUNDS)
    }
}

private fun Application.secure() {
    install(TlsSessions)
    install(TlsPeers) { session { call -> call.attributes.getOrNull(TlsSessionKey) } }
}
