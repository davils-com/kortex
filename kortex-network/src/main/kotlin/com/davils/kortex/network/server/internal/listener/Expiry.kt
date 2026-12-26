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

import com.davils.kapi.runtime.server.PeerAttributes
import com.davils.krypt.x509.Certificate
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration

internal fun Application.expire(clock: Clock) {
    intercept(ApplicationCallPipeline.Call) {
        val certificates = call.attributes.getOrNull(PeerAttributes.certificates)
        certificates?.firstOrNull()?.let { certificate -> serveUntilExpiry(this, remainingOf(certificate, clock)) }
    }
}

private suspend fun serveUntilExpiry(context: PipelineContext<Unit, PipelineCall>, remaining: Duration) {
    val served = withTimeoutOrNull(remaining) { context.proceed() }
    if (served == null) expired(context)
}

private fun remainingOf(certificate: Certificate, clock: Clock): Duration {
    val now = clock.now()
    val remaining = certificate.notAfter - now
    return remaining.takeIf { now >= certificate.notBefore } ?: Duration.ZERO
}

private suspend fun expired(context: PipelineContext<Unit, PipelineCall>) {
    val call = context.call
    if (!call.response.isCommitted) call.respond(HttpStatusCode.Unauthorized)
    closeConnectionAfterAnswer(call)
    context.finish()
}
