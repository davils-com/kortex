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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.plugin.kron.JobDefinition
import com.davils.kortex.plugin.kron.SchedulingEvent
import com.davils.kortex.plugin.kron.SkipReason
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId
import com.davils.kron.core.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration

internal class Lead(
    private val coordination: Coordination,
    private val lease: String,
    private val retention: Duration,
    private val announcer: Announcer,
) {
    private val held: MutableStateFlow<Fence?> = MutableStateFlow(null)

    val fence: StateFlow<Fence?> = held.asStateFlow()

    fun guarded(definition: JobDefinition): suspend JobContext.() -> Unit = {
        val reason = claimed(id, scheduledAt.toEpochMilliseconds())
        if (reason == null) definition.action(this)
        reason?.let { found -> announcer.announce(SchedulingEvent.Skipped(id, scheduledAt, found)) }
    }

    suspend fun follow(holder: String, ttl: Duration, scheduler: Scheduler, coordinated: Set<JobId>) {
        coordination.campaign(lease, holder, ttl).collect { leadership ->
            val fence = (leadership as? Leadership.Leading)?.fence
            held.value = fence
            val jobs = scheduler.jobs.value.filter { job -> job.id in coordinated }
            if (fence == null) jobs.forEach { job -> job.pause() }
            if (fence != null) jobs.forEach { job -> job.resume() }
            announcer.announce(SchedulingEvent.LeadChanged(isLeading = fence != null))
        }
    }

    private suspend fun claimed(id: JobId, scheduledAt: Long): SkipReason? {
        val fence = held.value ?: return SkipReason.NOT_LEADING
        val claim = coordination.claim(
            lease = lease,
            fence = fence,
            key = "${id.value}.$scheduledAt",
            retention = retention,
        )
        return reasonOf(claim)
    }

    private fun reasonOf(claim: Outcome<Claim, CoordinationFailure>): SkipReason? = when (claim) {
        is Outcome.Success -> SkipReason.TAKEN.takeIf { claim.value == Claim.TAKEN }
        is Outcome.Failure -> skips[claim.failure] ?: SkipReason.UNAVAILABLE
    }

    private companion object {
        private val skips: Map<CoordinationFailure, SkipReason> = mapOf(
            CoordinationFailure.Fenced to SkipReason.FENCED,
            CoordinationFailure.Indeterminate to SkipReason.INDETERMINATE,
        )
    }
}
