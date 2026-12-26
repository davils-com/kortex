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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.extension

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.info
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.core.logging.fixture.Greeted
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

private const val EARLY: String = "early"
private const val LATE: String = "late"

class HeldEventsTest : FunSpec({
    test("reach the log even when the addon started before it") {
        val sink = CapturingSink()
        val held = HeldEvents(Greeted.TOPIC)
        val names = mapOf(Greeted() to EARLY, Greeted() to LATE)
        val (early, late) = names.keys.toList()
        val eager = createAddon(id = "com.acme.eager") {
            extend(EventLogs, EventLog(Greeted.TOPIC) { event -> info { names.getValue(event) } })
            started { held.follow(this) }
            start { held.send(early) }
        }
        val hosted: HostBuilder.() -> Unit = {
            install(eager)
            install(Logging) { kheck { sink("memory", sink) } }
        }
        withTestService(configure = { kaddon(hosted) }) {
            held.send(late)
            eventually(5.seconds) {
                sink.messages.filter { message -> message in names.values } shouldBe listOf(EARLY, LATE)
            }
        }
        held.toString() shouldBe "HeldEvents(kortex.test.greetings)"
    }
})
