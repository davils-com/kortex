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

package com.davils.kortex.addon.postgres.internal

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.postgres.PostgresEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val NAME: String = "postgres"

class PostgresLogsTest : FunSpec({
    context("the events of the addon") {
        test("become log lines of their level") {
            val logger = RecordingLogger()
            val expiry = Instant.parse("2027-01-01T00:00:00Z")
            val events = listOf(
                PostgresEvent.Migrated(database = NAME, part = "outbox", applied = 1, version = "1"),
                PostgresEvent.Migrated(database = NAME, part = "outbox", applied = 0, version = null),
                PostgresEvent.TlsRotated(database = NAME, expiresAt = expiry),
                PostgresEvent.TlsRotated(database = NAME, expiresAt = null),
                PostgresEvent.TlsRefused(database = NAME, reason = "Missing"),
                PostgresEvent.Interrupted(database = NAME, timeout = 5.seconds),
            )
            events.forEach { event -> logger.log(event) }
            val levels = logger.records.map { record -> record.level }
            levels shouldContainExactly listOf(
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
            )
            events.map { event -> event.toString() } shouldContainExactly listOf(
                "Migrated(postgres, part=outbox, applied=1, version=1)",
                "Migrated(postgres, part=outbox, applied=0, version=none)",
                "TlsRotated(postgres, expiresAt=2027-01-01T00:00:00Z)",
                "TlsRotated(postgres, expiresAt=none)",
                "TlsRefused(postgres, reason=Missing)",
                "Interrupted(postgres, timeout=5s)",
            )
            events.map { event -> event.database }.toSet() shouldBe setOf(NAME)
        }
    }
})
