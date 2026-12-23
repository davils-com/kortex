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

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.principal.Principal
import com.davils.kortex.network.server.MeshAuthorizer
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.response.respond

internal fun Application.authorize(authorizers: List<MeshAuthorizer>) {
    intercept(ApplicationCallPipeline.Call) {
        val caller = callerOf(call.attributes)
        val isAllowed = caller != null && isAllowedBy(authorizers, caller)
        if (!isAllowed) {
            call.respond(HttpStatusCode.Forbidden)
            finish()
        }
    }
}

private suspend fun isAllowedBy(authorizers: List<MeshAuthorizer>, caller: Principal): Boolean =
    authorizers.all { authorizer -> attempted { authorizer.allows(caller) }.getOrNull() == true }
