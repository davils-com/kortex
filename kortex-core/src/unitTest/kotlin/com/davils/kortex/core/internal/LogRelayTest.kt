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

package com.davils.kortex.core.internal

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.record.LogEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val NAME: String = "acme"

private const val FIRST: String = "first"

private const val SECOND: String = "second"

private const val EARLY: String = "early"

private const val CAPACITY: Int = 2

private const val EXCESS: Int = 3

private const val WRITERS: Int = 8

private const val RECORDS: Int = 200

private val RecordingLogger.messages: List<String> get() = records.map { record -> record.message }

private suspend fun writing(
    relay: LogRelay,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    meanwhile: () -> Unit,
) {
    coroutineScope {
        repeat(WRITERS) { writer ->
            launch(dispatcher) {
                val logger = relay.logger.child("writer-$writer")
                repeat(RECORDS) { index -> logger.info { "$writer-$index" } }
            }
        }
        launch(dispatcher) { meanwhile() }
    }
}

class LogRelayTest : FunSpec({
    context("a logger before its logging opened") {
        test("keeps its records with their names and hands them on in order") {
            val relay = LogRelay()
            val child = relay.logger.child(NAME).child("ledger")
            relay.logger.info { FIRST }
            child.info { SECOND }
            val logging = RecordingLogger()
            relay.attach(logging) shouldBe 0
            child.info { "third" }
            logging.messages shouldBe listOf(FIRST, SECOND, "third")
            logging.records.map { record -> record.logger.value } shouldBe listOf("", "acme.ledger", "acme.ledger")
        }

        test("drops what exceeds its capacity and tells how much") {
            val relay = LogRelay(capacity = CAPACITY)
            repeat(CAPACITY + EXCESS) { index -> relay.logger.info { "$index" } }
            val logging = RecordingLogger()
            relay.attach(logging) shouldBe EXCESS
            logging.messages shouldBe listOf("0", "1")
            relay.attach(logging) shouldBe 0
        }

        test("is enabled for every level but off") {
            val logger = LogRelay().logger
            logger.isEnabled(LogLevel.Trace) shouldBe true
            logger.isEnabled(LogLevel.Off) shouldBe false
        }

        test("shows its name") {
            val child = LogRelay().logger.child(NAME)
            child.name.value shouldBe NAME
            child.toString() shouldBe "RelayLogger(acme)"
        }
    }

    context("a logger whose logging changes") {
        test("writes nothing once it is detached and to the next one once that is attached") {
            val relay = LogRelay()
            val child = relay.logger.child(NAME)
            val first = RecordingLogger()
            val second = RecordingLogger()
            val _ = relay.attach(first)
            child.info { FIRST }
            relay.detach()
            child.isEnabled(LogLevel.Error) shouldBe false
            child.info { "nobody" }
            val _ = relay.attach(second)
            child.info { SECOND }
            first.messages shouldBe listOf(FIRST)
            second.messages shouldBe listOf(SECOND)
        }

        test("hands on at once what a logger still wanted to keep while it was attached") {
            val relay = LogRelay()
            val logging = RecordingLogger()
            relay.attach(logging) shouldBe 0
            val late = LogRelay.EarlyRecord(
                path = listOf(NAME),
                level = LogLevel.Info,
                event = LogEvent(message = "late"),
            )
            relay.keep(late)
            logging.messages shouldBe listOf("late")
        }

        test("forgets what it kept when no logging opens") {
            val relay = LogRelay()
            relay.logger.info { EARLY }
            relay.detach()
            val logging = RecordingLogger()
            relay.attach(logging) shouldBe 0
            logging.messages shouldBe emptyList()
        }

        test("stays quiet when the logging cannot make the logger") {
            val relay = LogRelay()
            val child = relay.logger.child(NAME)
            child.info { EARLY }
            val _ = relay.attach(object : Logger by Logger.None {
                override fun child(name: String): Logger = error("broken")
            })
            child.isEnabled(LogLevel.Error) shouldBe false
        }
    }

    context("loggers that write while the logging opens") {
        test("lose no record and write none twice") {
            val relay = LogRelay(capacity = WRITERS * RECORDS)
            val logging = RecordingLogger()
            writing(relay) { val _ = relay.attach(logging) }
            val expected = List(WRITERS) { writer -> List(RECORDS) { index -> "$writer-$index" } }
            logging.messages shouldContainExactlyInAnyOrder expected.flatten()
        }
    }
})
