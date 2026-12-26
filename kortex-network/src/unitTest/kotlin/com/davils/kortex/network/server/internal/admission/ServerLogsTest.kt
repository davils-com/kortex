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

package com.davils.kortex.network.server.internal.admission

import com.davils.kore.kheck.LogLevel
import com.davils.kortex.network.internal.Repeats
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent
import com.davils.kortex.network.server.internal.admission.fixture.Logs
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val FAILURE: String = "IOException"

class ServerLogsTest : FunSpec({
    context("the logs of the listeners") {
        test("warn when a listener starts shedding and inform when it stops") {
            val logs = Logs()
            val repeats = Repeats()
            logs.log(ServerEvent.SheddingStarted(Exposure.Mesh), repeats)
            logs.log(ServerEvent.SheddingStopped(Exposure.Mesh), repeats)
            logs.log(ServerEvent.HandshakesRefused(Exposure.Mesh), repeats)
            logs.entries shouldBe listOf(
                LogLevel.Warn to "The listener is overloaded and refuses calls",
                LogLevel.Info to "The listener is no longer overloaded",
                LogLevel.Warn to "The listener refuses TLS handshakes",
            )
        }

        test("write a trouble of the engine once, also when it names no exception") {
            val logs = Logs()
            val repeats = Repeats()
            val unnamed = ServerEvent.EngineTroubled(exposure = Exposure.Mesh, failureType = null)
            repeat(times = 2) { logs.log(unnamed, repeats) }
            logs.entries.size shouldBe 1
            logs.entries.single().first shouldBe LogLevel.Error
            logs.log(ServerEvent.EngineTroubled(exposure = Exposure.Mesh, failureType = FAILURE), repeats)
            logs.entries.size shouldBe 2
        }
    }

    context("the events of the listeners") {
        test("name their listener and the type of a failure and nothing else") {
            val exposure = Exposure.Mesh
            ServerEvent.HandshakesRefused(exposure).toString() shouldBe "HandshakesRefused(Mesh)"
            ServerEvent.CallFailed(exposure, FAILURE).toString() shouldBe "CallFailed(Mesh, $FAILURE)"
            ServerEvent.EngineTroubled(exposure, FAILURE).toString() shouldBe "EngineTroubled(Mesh, $FAILURE)"
            ServerEvent.EngineTroubled(exposure, null).toString() shouldBe "EngineTroubled(Mesh, unnamed)"
        }
    }
})
