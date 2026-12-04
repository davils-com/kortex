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

package com.davils.kortex.server.internal.listener

import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.ServerSettingsBuilder
import com.davils.kapi.runtime.server.ipc.IpcPeers
import com.davils.kapi.runtime.server.tls.TlsPeers
import com.davils.kollect.core.meter.ExplicitBounds
import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.internal.tls.TlsSessionKey
import com.davils.kortex.server.internal.tls.TlsSessions
import io.ktor.server.application.Application
import io.ktor.server.application.ServerConfig
import io.ktor.server.application.install
import io.ktor.server.application.serverConfig
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.routing.routing
import org.slf4j.helpers.NOPLogger

private const val EXPOSURE: String = "exposure"

private val LATENCY_BOUNDS: ExplicitBounds =
    ExplicitBounds.of(0.001, 0.0025, 0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0, 10.0, 30.0)

internal fun configOf(pipeline: Pipeline, serving: Serving): ServerConfig {
    val environment = applicationEnvironment { log = NOPLogger.NOP_LOGGER }
    return serverConfig(environment) {
        parentCoroutineContext = pipeline.scope.coroutineContext
        developmentMode = false
        watchPaths = emptyList()
        module { serve(serving, pipeline) }
    }
}

private fun Application.serve(serving: Serving, pipeline: Pipeline) {
    admit(serving.gate)
    propagate(
        isDeadlineHonored = serving.exposure != Exposure.Public,
        minimumDeadline = serving.minimumDeadline,
        timeSource = pipeline.timeSource,
    )
    if (serving.isSecure) secure()
    if (serving.exposure == Exposure.Ipc) install(IpcPeers)
    install(Kapi) {
        observe(pipeline, serving.exposure)
        admission(serving.admission)
        entropy = pipeline.entropy
    }
    if (serving.exposure == Exposure.Mesh || serving.exposure == Exposure.Ipc) identify()
    if (serving.authorizers.isNotEmpty()) authorize(serving.authorizers)
    val exposed = serving.routes.filter { route -> serving.exposure in route.exposures }
    routing { exposed.forEach { route -> route.mount(this) } }
}

private fun ServerSettingsBuilder.observe(pipeline: Pipeline, exposure: Exposure) {
    telemetry {
        meters(pipeline.meters)
        tracer = pipeline.tracer
        attribute(name = EXPOSURE, value = exposure.name.lowercase())
        durationBounds(LATENCY_BOUNDS)
    }
}

private fun Application.secure() {
    install(TlsSessions)
    install(TlsPeers) { session { call -> call.attributes.getOrNull(TlsSessionKey) } }
}
