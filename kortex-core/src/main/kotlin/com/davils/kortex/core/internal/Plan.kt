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

package com.davils.kortex.core.internal

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.HostIdentityBuilder
import com.davils.kaddon.core.TelemetryBuilder
import com.davils.knot.failure.FailureHandlerBuilder
import com.davils.knot.shutdown.ShutdownBuilder
import com.davils.knot.shutdown.log.FailureLogging

internal class Plan {
    var identity: (HostIdentityBuilder.() -> Unit)? = null
    var telemetry: TelemetryBuilder.() -> Unit = {}
    var shutdown: ShutdownBuilder.() -> Unit = {}
    var failure: FailureHandlerBuilder.() -> Unit = {}
    var failureDetail: FailureLogging = FailureLogging.Type
    var kaddon: HostBuilder.() -> Unit = {}

    companion object {
        const val IDENTITY: String = "identity"
        const val TELEMETRY: String = "telemetry"
        const val SHUTDOWN: String = "shutdown"
        const val FAILURE: String = "failure"
        const val KADDON: String = "kaddon"
    }
}
