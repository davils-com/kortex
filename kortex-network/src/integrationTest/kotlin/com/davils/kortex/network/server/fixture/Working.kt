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
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import kotlinx.coroutines.delay
import kotlin.time.Duration

internal const val WORK_PATH: String = "/work"

private const val OK: Int = 200

internal fun working(serviceTime: Duration): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.acme.working") {
        val work = Operation(name = "work", method = "GET", path = WORK_PATH) { _ ->
            delay(serviceTime)
            reply(OK)
        }
        extend(Routes, RouteContribution(setOf(Exposure.Public)) { operation(work) })
        start { WORK_PATH }
    }
