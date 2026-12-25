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

package com.davils.kortex.network.server.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.operation
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import io.ktor.server.plugins.NotFoundException
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.get
import java.io.IOException

internal const val FAILING_PATH: String = "/failing"
internal const val RAW_PATH: String = "/raw"
internal const val MISSING_PATH: String = "/missing"
internal const val BREAKING_PATH: String = "/breaking"
internal const val DETAIL: String = "synthetic detail"

internal fun failing(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.failing") {
    val failing = Operation(name = "failing", method = "GET", path = FAILING_PATH) { error(DETAIL) }
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Public)) {
            operation(failing)
            get(RAW_PATH) { throw IOException(DETAIL) }
            get(MISSING_PATH) { throw NotFoundException(DETAIL) }
            get(BREAKING_PATH) {
                call.respondTextWriter {
                    write("begun")
                    flush()
                    error(DETAIL)
                }
            }
        },
    )
    start { FAILING_PATH }
}
