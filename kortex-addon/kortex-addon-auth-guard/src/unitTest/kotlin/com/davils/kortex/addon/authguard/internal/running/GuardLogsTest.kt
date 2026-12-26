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

package com.davils.kortex.addon.authguard.internal.running

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.authguard.AuthGuardEvent
import com.davils.kortex.addon.authguard.permission.DecisionReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val REFUND: String = "payment.refund"

class GuardLogsTest : FunSpec({
    context("the log of the addon") {
        test("has a record for every event") {
            val logger = RecordingLogger()
            val events = listOf(
                AuthGuardEvent.Current to LogLevel.Info,
                AuthGuardEvent.Outdated to LogLevel.Error,
                AuthGuardEvent.Undeclared(REFUND) to LogLevel.Error,
                AuthGuardEvent.Probed(REFUND, DecisionReason.Unmet) to LogLevel.Info,
                AuthGuardEvent.CatalogRefused to LogLevel.Error,
            )
            events.forEach { (event, _) -> logger.log(event) }
            logger.records.map { record -> record.level } shouldBe events.map { (_, level) -> level }
            val told = events.joinToString { (event, _) -> "$event" }
            told shouldContain "Undeclared($REFUND), Probed($REFUND, Unmet), CatalogRefused"
        }
    }
})
