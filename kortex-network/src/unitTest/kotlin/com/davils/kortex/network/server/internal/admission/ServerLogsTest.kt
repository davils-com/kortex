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
    }
})
