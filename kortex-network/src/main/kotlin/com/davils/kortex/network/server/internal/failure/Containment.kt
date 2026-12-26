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

package com.davils.kortex.network.server.internal.failure

import com.davils.kore.core.failure.attempted
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.engine.defaultExceptionStatusCode
import io.ktor.server.response.ApplicationSendPipeline
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.util.cio.ChannelIOException

private const val PROBLEM: String =
    """{"type":"about:blank","title":"The server could not answer","status":500,"code":"kortex.server.internal"}"""

internal fun Application.contain(signals: FailureSignals) {
    intercept(ApplicationCallPipeline.Setup) {
        val failure = attempted { proceed() }.exceptionOrNull()
        if (failure != null) {
            answer(call, failure, signals)
            finish()
        }
    }
    sendPipeline.intercept(ApplicationSendPipeline.After) { content ->
        if (content is OutgoingContent.WriteChannelContent) proceedWith(WatchedContent(content, signals))
    }
}

private suspend fun answer(call: ApplicationCall, failure: Throwable, signals: FailureSignals) {
    val isAnswerable = failure !is ChannelIOException && !call.response.isCommitted
    if (!isAnswerable) throw failure
    val status = defaultExceptionStatusCode(failure)
    if (status != null) return call.respond(status)
    signals.failed(failure)
    call.respondText(
        text = PROBLEM,
        contentType = ContentType.Application.ProblemJson,
        status = HttpStatusCode.InternalServerError,
    )
}
