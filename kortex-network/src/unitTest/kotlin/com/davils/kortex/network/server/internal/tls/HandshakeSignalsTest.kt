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

package com.davils.kortex.network.server.internal.tls

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.core.eventBus
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val REPORTED: Int = 3

class HandshakeSignalsTest : FunSpec({
    context("the refused handshakes of a listener") {
        test("are reported again only after ten seconds without one") {
            coroutineScope {
                val bus = eventBus(this)
                val time = TestTimeSource()
                val meters = meterRegistry()
                val mesh = HandshakeSignals(exposure = Exposure.Mesh, events = bus, meters = meters, timeSource = time)
                val public = HandshakeSignals(
                    exposure = Exposure.Public,
                    events = bus,
                    meters = meterRegistry(),
                    timeSource = time,
                )
                val seen = Channel<ServerEvent>(Channel.UNLIMITED)
                bus[ServerEvent.TOPIC].consume(name = "probe") { handle { envelope -> seen.send(envelope.payload) } }
                mesh.refused(HandshakeRefusal.Failed)
                time += HandshakeSignals.QUIET - 1.seconds
                mesh.refused(HandshakeRefusal.Failed)
                time += HandshakeSignals.QUIET
                mesh.refused(HandshakeRefusal.Failed)
                public.refused(HandshakeRefusal.Failed)
                val events = withTimeout(20.seconds) { List(REPORTED) { seen.receive() } }
                events.map(ServerEvent::toString) shouldBe listOf(
                    "HandshakesRefused(Mesh)",
                    "HandshakesRefused(Mesh)",
                    "HandshakesRefused(Public)",
                )
                bus.close()
            }
        }
    }
})
