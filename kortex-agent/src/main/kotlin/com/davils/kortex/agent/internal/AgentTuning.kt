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

package com.davils.kortex.agent.internal

import com.davils.kortex.agent.MeshAgent
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

internal class AgentTuning(private val held: Deferred<MeshAgent>) : TuningSource {
    @Volatile
    private var agent: MeshAgent? = null

    override fun patchesOf(section: String): Flow<RemotePatch?> = flow {
        val found = held.await()
        agent = found
        emitAll(found.patchesOf(section))
    }

    override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
        agent?.acknowledge(section = section, patch = patch, isApplied = isApplied)
    }
}
