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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kron.core.JobId
import com.davils.kron.core.JobRecord
import com.davils.kron.core.JobStore
import com.davils.kron.kaml.JobRecordCodec
import com.davils.kron.kaml.RecordDecoding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

internal class JobRecords(private val term: Term, private val signals: JobSignals) : JobStore {
    private val codec: JobRecordCodec = JobRecordCodec()
    private val fetched: MutableStateFlow<Map<JobId, JobRecord>> = MutableStateFlow(emptyMap())
    private val forgotten: MutableStateFlow<Set<JobId>> = MutableStateFlow(emptySet())

    suspend fun fetch(id: JobId): Boolean = when (val loaded = term.load(id.value)) {
        is Outcome.Success -> {
            val record = loaded.value?.let { text -> recordOf(id, text) }
            fetched.update { found -> found - id + listOfNotNull(record).associateBy { known -> known.id } }
            true
        }

        is Outcome.Failure -> {
            failed(id = id, operation = "load", failure = loaded.failure)
            false
        }
    }

    fun forget(id: JobId) {
        forgotten.update { found -> found + id }
    }

    override suspend fun load(id: JobId): JobRecord? = fetched.value[id]

    override suspend fun save(record: JobRecord) {
        val saved = term.save(key = record.id.value, value = codec.encode(record))
        reported(id = record.id, operation = "save", outcome = saved)
    }

    override suspend fun remove(id: JobId) {
        val isForgotten = id in forgotten.getAndUpdate { found -> found - id }
        if (isForgotten) reported(id = id, operation = "remove", outcome = term.remove(id.value))
    }

    private fun recordOf(id: JobId, text: String): JobRecord? {
        val decoded = codec.decode(text) as? RecordDecoding.Decoded
        val record = decoded?.record.takeIf { found -> found?.id == id }
        if (record == null) failed(id = id, operation = "decode", failure = null)
        return record
    }

    private fun reported(id: JobId, operation: String, outcome: Outcome<Unit, CoordinationFailure>) {
        when (outcome) {
            is Outcome.Success -> signals.stateKept(id)
            is Outcome.Failure -> failed(id = id, operation = operation, failure = outcome.failure)
        }
    }

    private fun failed(id: JobId, operation: String, failure: CoordinationFailure?) {
        signals.stateFailed(JobsEvent.StateFailed(id = id, operation = operation, failure = failure))
    }
}
