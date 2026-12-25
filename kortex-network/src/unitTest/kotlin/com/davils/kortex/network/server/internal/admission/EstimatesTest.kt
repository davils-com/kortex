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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val OPERATION: String = "work"

class EstimatesTest : FunSpec({
    context("an estimate") {
        test("is unknown until the operation was measured often enough") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 2)
            estimates.of(OPERATION).shouldBeNull()
            estimates.record(OPERATION, 10.milliseconds)
            estimates.of(OPERATION).shouldBeNull()
            estimates.record(OPERATION, 10.milliseconds)
            estimates.of(OPERATION) shouldBe 10.milliseconds
        }

        test("is the median, which no single slow call moves") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 1)
            repeat(times = 5) { estimates.record(OPERATION, 10.milliseconds) }
            estimates.record(OPERATION, 8.seconds)
            estimates.of(OPERATION) shouldBe 10.milliseconds
        }

        test("follows an operation that stays slower") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 1)
            repeat(Estimates.WINDOW) { estimates.record(OPERATION, 10.milliseconds) }
            repeat(Estimates.WINDOW / 2) { estimates.record(OPERATION, 1.seconds) }
            estimates.of(OPERATION) shouldBe 10.milliseconds
            estimates.record(OPERATION, 1.seconds)
            estimates.of(OPERATION) shouldBe 1.seconds
        }

        test("lets one late call through every interval to learn from it") {
            val time = TestTimeSource()
            val estimates = Estimates(time, minimumSamples = 1)
            estimates.record(OPERATION, 1.seconds)
            estimates.isLate(OPERATION, 2.seconds) shouldBe false
            estimates.isLate(OPERATION, 10.milliseconds) shouldBe true
            time += Estimates.PROBE_INTERVAL
            estimates.isLate(OPERATION, 10.milliseconds) shouldBe false
            estimates.isLate(OPERATION, 10.milliseconds) shouldBe true
        }

        test("holds up no call before the operation was measured often enough") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 2)
            estimates.isLate(OPERATION, 1.milliseconds) shouldBe false
            estimates.record(OPERATION, 1.seconds)
            estimates.isLate(OPERATION, 1.milliseconds) shouldBe false
            estimates.record(OPERATION, 1.seconds)
            estimates.isLate(OPERATION, 1.milliseconds) shouldBe true
        }

        test("ignores a handler that never ran or took no measurable time") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 1)
            estimates.record(OPERATION, Duration.ZERO)
            estimates.record(OPERATION, Duration.INFINITE)
            estimates.record(OPERATION, (-1).milliseconds)
            estimates.of(OPERATION).shouldBeNull()
            estimates.size shouldBe 0
        }

        test("tracks at most the bound of operations and measures no further one") {
            val estimates = Estimates(TestTimeSource(), minimumSamples = 1)
            repeat(Estimates.MAX_OPERATIONS) { index -> estimates.record("operation-$index", 1.milliseconds) }
            estimates.record("one-too-many", 1.milliseconds)
            estimates.size shouldBe Estimates.MAX_OPERATIONS
            estimates.of("one-too-many").shouldBeNull()
            estimates.record("operation-0", 1.milliseconds)
            estimates.of("operation-0") shouldBe 1.milliseconds
        }
    }
})
