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

import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.concurrency.AdmissionGate
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelineContext

private const val RETRY_SECONDS: String = "1"

internal fun Application.admit(gate: AdmissionGate) {
    intercept(ApplicationCallPipeline.Setup) {
        gate.tryEnter()?.use { proceed() } ?: refuse(this)
    }
}

private suspend fun refuse(context: PipelineContext<Unit, PipelineCall>) {
    val call = context.call
    call.response.headers.append(name = HttpHeaders.RetryAfter, value = RETRY_SECONDS)
    call.respond(HttpStatusCode.ServiceUnavailable)
    context.finish()
}
