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

package com.davils.kortex.plugin.kron.internal

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.Fence
import com.davils.kron.core.JobId
import com.davils.kron.core.JobRecord
import com.davils.kron.core.JobStore
import kotlinx.coroutines.flow.StateFlow

internal class CoordinatedJobStore(
    private val coordination: Coordination,
    private val lease: String,
    private val fence: StateFlow<Fence?>,
    private val coordinated: Set<JobId>,
) : JobStore {
    override suspend fun load(id: JobId): JobRecord? {
        val loaded = coordination.load(lease, keyOf(id))
        val text = loaded.getOrNull()?.takeIf { _ -> id in coordinated }
        return text?.let { found -> Records.decode(id, found) }
    }

    override suspend fun save(record: JobRecord) {
        val held = fence.value ?: return
        if (record.id !in coordinated) return
        coordination.save(lease = lease, fence = held, key = keyOf(record.id), value = Records.encode(record))
    }

    override suspend fun remove(id: JobId) {
        val held = fence.value ?: return
        if (id !in coordinated) return
        coordination.remove(lease, held, keyOf(id))
    }

    private fun keyOf(id: JobId): String = id.value + RECORD_SUFFIX

    private companion object {
        private const val RECORD_SUFFIX: String = ".record"
    }
}
