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

package com.davils.kortex.core.process

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.fixture.RecordingProcess
import com.davils.kortex.core.kortex
import com.davils.kortex.core.process.fixture.named
import com.davils.kortex.core.process.fixture.withScope
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

class ProcessTest : FunSpec({
    context("the tie as an addon") {
        test("hands out what the service bound and is listed with the addons of the host") {
            withScope { scope ->
                val service = kortex(scope) {
                    named()
                    kaddon { install(Process) { bindTo(RecordingProcess()) } }
                }
                service.start().failureOrNull() shouldBe null
                service.host.addons.find(Process) shouldBeSameInstanceAs service.process
                service.stop().isClean shouldBe true
            }
        }
    }

    context("the configuration of the tie") {
        test("is tuned at most once") {
            val builder = ProcessBuilder()
            builder.bindTo(RecordingProcess())
            builder.bindTo(RecordingProcess())
            builder.validate().violations.map { found -> found.code } shouldBe listOf(ViolationCode.DUPLICATE)
        }

        test("shows whether the platform is tuned") {
            val configuration = ProcessBuilder().build()
            configuration.toString() shouldBe "ProcessConfiguration(isTuned=false)"
        }
    }
})
