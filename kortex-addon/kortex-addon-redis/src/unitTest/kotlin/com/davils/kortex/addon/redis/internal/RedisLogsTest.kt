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

package com.davils.kortex.addon.redis.internal

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.redis.RedisEvent
import com.davils.kortex.addon.redis.RedisTopology
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SERVER: String = "redis"

class RedisLogsTest : FunSpec({
    context("the log of the addon") {
        test("has a record for every event") {
            val logger = RecordingLogger()
            val events = listOf(
                RedisEvent.Reached(server = SERVER, topology = RedisTopology.Cluster),
                RedisEvent.TlsRotated(server = SERVER, expiresAt = Instant.DISTANT_FUTURE),
                RedisEvent.TlsRotated(server = SERVER, expiresAt = null),
                RedisEvent.TlsRefused(server = SERVER, reason = "unreadable"),
                RedisEvent.Interrupted(server = SERVER, timeout = 1.seconds),
            )
            events.forEach { event -> logger.log(event) }
            logger.records.map { record -> record.level } shouldBe listOf(
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Info,
                LogLevel.Warn,
                LogLevel.Warn,
            )
            val servers = logger.records.map { record -> "${record.fields["server"]}" }
            servers.toSet().size shouldBe 1
            events.joinToString() shouldContain "TlsRotated(redis, expiresAt=none)"
        }
    }
})
