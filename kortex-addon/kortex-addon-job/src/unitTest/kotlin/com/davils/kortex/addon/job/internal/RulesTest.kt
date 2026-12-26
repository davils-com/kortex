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

package com.davils.kortex.addon.job.internal

import com.davils.kortex.addon.job.JobStatus
import com.davils.kortex.addon.job.JobsModel
import com.davils.kron.core.JobState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.datetime.TimeZone

class RulesTest : FunSpec({
    context("a text of the configuration") {
        test("is neither an expression nor a zone when it cannot be read as one") {
            cronOf("never") shouldBe null
            cronOf("0 3 * * *") shouldNotBe null
            zoneOf("Nowhere/Land") shouldBe null
            zoneOf("UTC")?.id shouldBe "UTC"
            JobsModel(zone = "Nowhere/Land").timeZone shouldBe TimeZone.UTC
        }
    }

    context("a state of the scheduler") {
        test("is the state of the job") {
            val states = listOf(
                JobState.Running,
                JobState.Paused,
                JobState.Completed,
                JobState.Cancelled,
            )
            states.map(::statusOf) shouldBe listOf(
                JobStatus.Running,
                JobStatus.Paused,
                JobStatus.Completed,
                JobStatus.Completed,
            )
        }
    }
})
