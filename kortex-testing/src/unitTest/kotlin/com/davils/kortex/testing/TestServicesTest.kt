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

package com.davils.kortex.testing

import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceState
import com.davils.kortex.core.plugin.createPlugin
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.flow.MutableStateFlow

private const val ANSWER: String = "answer"

private val Answering = createPlugin<String>(name = ANSWER) { start { ANSWER } }

private val Failing = createPlugin<String>(name = "failing") { start { error("cannot start") } }

class TestServicesTest : FunSpec({
    context("a service of a test") {
        test("runs started with its plugins and the default identity and is stopped afterwards") {
            val seen = MutableStateFlow<Service?>(null)
            val answer = withTestService(configure = { install(Answering) }) { tested ->
                seen.value = tested
                tested.state.value shouldBe ServiceState.Running
                tested.identity.name shouldBe TestServiceDefaults.NAME
                tested.identity.instance shouldBe TestServiceDefaults.INSTANCE
                tested.plugin(Answering)
            }
            answer shouldBe ANSWER
            checkNotNull(seen.value).state.value shouldBe ServiceState.Stopped
        }

        test("refuses to run a test whose service did not start, and stops it") {
            val refusal = shouldThrow<IllegalStateException> {
                withTestService(configure = { install(Failing) }) { }
            }
            refusal.message shouldContain "did not start"
        }

        test("stops the service when the test fails") {
            val seen = MutableStateFlow<Service?>(null)
            shouldThrow<IllegalArgumentException> {
                withTestService(name = "named", version = "2.0.0", configure = { install(Answering) }) { tested ->
                    seen.value = tested
                    tested.identity.name shouldBe "named"
                    throw IllegalArgumentException(ANSWER)
                }
            }
            checkNotNull(seen.value).state.value shouldBe ServiceState.Stopped
        }
    }
})
