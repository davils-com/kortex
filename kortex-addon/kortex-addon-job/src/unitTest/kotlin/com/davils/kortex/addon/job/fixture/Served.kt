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

package com.davils.kortex.addon.job.fixture

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.job.JobBoard
import com.davils.kortex.addon.job.JobHandle
import com.davils.kortex.addon.job.JobRefusal
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.core.Service
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome

internal class Served(val service: Service, private val witness: ServiceWitness) {
    val board: JobBoard = checkNotNull(service.addon(Jobs)) { "The addon Jobs is not installed" }

    fun job(id: JobId): JobHandle = checkNotNull(board[id]) { "There is no job $id" }

    suspend fun health(): HealthStatus = witness.health("jobs").status
}

internal fun Outcome<*, JobRefusal>.refusal(): JobRefusal? = failureOrNull()

internal fun Served.outcomeOf(id: JobId): JobOutcome? {
    val run = job(id).lastRun.value
    return run?.outcome
}
