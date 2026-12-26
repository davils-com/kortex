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
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

internal const val SOCKET_PATH: String = "/socket"
internal const val WEBSOCKET: String = "websocket"

private val switched: OutgoingContent = object : OutgoingContent.ProtocolUpgrade() {
    override val headers: Headers = headersOf(name = HttpHeaders.Upgrade, value = WEBSOCKET)

    override suspend fun upgrade(
        input: ByteReadChannel,
        output: ByteWriteChannel,
        engineContext: CoroutineContext,
        userContext: CoroutineContext,
    ): Job = CoroutineScope(userContext).launch { output.flushAndClose() }
}

internal fun upgrading(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.upgrading") {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Public)) { get(SOCKET_PATH) { call.respond(switched) } },
    )
    start { SOCKET_PATH }
}
