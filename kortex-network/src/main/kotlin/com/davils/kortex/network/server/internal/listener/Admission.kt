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

import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.concurrency.AdmissionGate
import com.davils.kortex.core.Rejection
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline

private const val RETRY_SECONDS: String = "1"

internal fun Application.admit(gate: AdmissionGate) {
    intercept(ApplicationCallPipeline.Setup) {
        gate.tryEnter()?.use { proceed() } ?: reject(
            context = this,
            status = HttpStatusCode.ServiceUnavailable,
            rejection = Rejection.Drain,
            retryAfter = RETRY_SECONDS,
        )
    }
}
