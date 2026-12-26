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

package com.davils.kortex.addon.job.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kron.core.JobId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlin.time.Duration

internal class JobSignals(private val announced: HeldEvents<JobsEvent>) {
    private val states: MutableStateFlow<Set<JobId>> = MutableStateFlow(emptySet())
    private val refusals: MutableStateFlow<Set<JobId>> = MutableStateFlow(emptySet())
    private val campaigns: MutableStateFlow<Boolean> = MutableStateFlow(false)

    val isTroubled: Boolean
        get() = campaigns.value || states.value.isNotEmpty() || refusals.value.isNotEmpty()

    fun send(event: JobsEvent) {
        announced.send(event)
    }

    fun interrupted(context: AddonContext, timeout: Duration) {
        Emitter(context.events, JobsEvent.TOPIC).send(JobsEvent.Interrupted(timeout))
    }

    fun stateFailed(event: JobsEvent.StateFailed) {
        val known = states.getAndUpdate { found -> found + event.id }
        if (event.id !in known) send(event)
    }

    fun stateKept(id: JobId) {
        states.update { found -> found - id }
    }

    fun statesLeft() {
        states.value = emptySet()
    }

    fun refused(event: JobsEvent.Refused) {
        refusals.update { found -> found + event.id }
        send(event)
    }

    fun offered(ids: Set<JobId>) {
        refusals.update { found -> found.filter { id -> id in ids }.toSet() }
    }

    fun campaignFailed(event: JobsEvent.CampaignFailed) {
        val isKnown = campaigns.getAndUpdate { true }
        if (!isKnown) send(event)
    }
}
