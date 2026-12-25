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

import com.davils.kortex.network.internal.MISDIRECTED
import com.davils.kortex.network.internal.SERVICE_HEADER
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.response.respond

private val misdirected: HttpStatusCode = HttpStatusCode(MISDIRECTED, "Misdirected Request")

internal fun Application.addressed(service: String) {
    intercept(ApplicationCallPipeline.Setup) {
        val meant = call.request.headers[SERVICE_HEADER]
        val isMisdirected = meant != null && meant != service
        if (isMisdirected) {
            val headers = call.response.headers
            headers.append(name = SERVICE_HEADER, value = service)
            call.respond(misdirected)
            finish()
        }
    }
}
