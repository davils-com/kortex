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

import com.davils.kaddon.core.HostState
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.Service
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.flow.MutableStateFlow

private const val ANSWER: String = "answer"

private val Answering = createAddon<String>(id = "com.acme.answering") { start { ANSWER } }

private val Failing = createAddon<String>(id = "com.acme.failing") { start { error("cannot start") } }

class TestServicesTest : FunSpec({
    context("a service of a test") {
        test("runs started with its addons and the default identity and is stopped afterwards") {
            val seen = MutableStateFlow<Service?>(null)
            val answer = withTestService(configure = { kaddon { install(Answering) } }) { tested ->
                seen.value = tested
                tested.host.state.value shouldBe HostState.Running
                tested.identity.name shouldBe TestServiceDefaults.NAME
                tested.identity.instance shouldBe TestServiceDefaults.INSTANCE
                tested.addon(Answering)
            }
            answer shouldBe ANSWER
            checkNotNull(seen.value).host.state.value shouldBe HostState.Stopped
        }

        test("refuses to run a test whose service did not start, and stops it") {
            val refusal = shouldThrow<IllegalStateException> {
                withTestService(configure = { kaddon { install(Failing) } }) { }
            }
            refusal.message shouldContain "did not start"
        }

        test("stops the service when the test fails") {
            val seen = MutableStateFlow<Service?>(null)
            shouldThrow<IllegalArgumentException> {
                withTestService(
                    name = "named",
                    version = SemanticVersion(major = 2, minor = 0, patch = 0),
                    configure = { kaddon { install(Answering) } },
                ) { tested ->
                    seen.value = tested
                    tested.identity.name shouldBe "named"
                    throw IllegalArgumentException(ANSWER)
                }
            }
            checkNotNull(seen.value).host.state.value shouldBe HostState.Stopped
        }
    }
})
