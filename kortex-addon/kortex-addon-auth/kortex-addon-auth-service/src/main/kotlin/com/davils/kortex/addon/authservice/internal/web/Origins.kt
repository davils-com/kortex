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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kapi.runtime.server.request.Request
import com.davils.kortex.addon.authservice.internal.login.Origin

private const val LONGEST_AGENT: Int = 256

internal class Origins(private val networks: Networks) {
    fun of(request: Request): Origin {
        val agents = request.headers.all("User-Agent")
        val agent = agents.firstOrNull().orEmpty()
        val shown = agent.take(LONGEST_AGENT).filterNot(Char::isISOControl)
        return Origin(
            network = networks.of(request),
            device = shown.takeIf(String::isNotBlank),
            token = Cookies.read(request.headers.all("Cookie"), Cookies.DEVICE),
        )
    }
}
