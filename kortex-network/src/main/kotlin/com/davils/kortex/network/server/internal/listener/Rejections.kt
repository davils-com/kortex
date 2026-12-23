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

import com.davils.kortex.core.Rejection
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelineContext

internal suspend fun reject(
    context: PipelineContext<Unit, PipelineCall>,
    status: HttpStatusCode,
    rejection: Rejection,
    retryAfter: String? = null,
) {
    val call = context.call
    val headers = call.response.headers
    headers.append(name = Rejection.HEADER, value = rejection.token)
    retryAfter?.let { seconds -> headers.append(name = HttpHeaders.RetryAfter, value = seconds) }
    call.respond(status)
    context.finish()
}
