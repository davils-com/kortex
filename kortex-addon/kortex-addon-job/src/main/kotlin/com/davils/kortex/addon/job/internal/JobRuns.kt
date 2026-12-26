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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobScope
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kron.core.JobContext

internal class JobRuns(
    private val context: AddonContext,
    private val signals: JobSignals,
    private val term: Term?,
) {
    suspend fun run(entry: JobEntry, run: JobContext) {
        if (entry.isAdmitted(run)) entry.guarded { begin(entry, run) }
    }

    private suspend fun begin(entry: JobEntry, run: JobContext) {
        val waited = context.clock.now() - run.firedAt
        if (waited > entry.definition.maxWait) {
            signals.send(JobsEvent.Delayed(id = run.id, scheduledAt = run.scheduledAt, waited = waited))
            throw RunRefusedException("The run waited too long")
        }
        val scope = JobScope(context = run, addons = context.addons, fence = term?.fence)
        if (isOwn(entry, run)) entry.act(scope)
    }

    private suspend fun isOwn(entry: JobEntry, run: JobContext): Boolean {
        val leading = term ?: return true
        val key = claimKeyOf(run.id, "${run.scheduledAt.toEpochMilliseconds()}")
        return when (val claimed = leading.claim(key)) {
            is Outcome.Success -> isClaimed(entry = entry, run = run, claim = claimed.value)
            is Outcome.Failure -> refuse(run, claimed)
        }
    }

    private fun isClaimed(entry: JobEntry, run: JobContext, claim: Claim): Boolean {
        if (claim == Claim.CLAIMED) return true
        entry.take(run.scheduledAt)
        signals.send(JobsEvent.Taken(run.id, run.scheduledAt))
        return false
    }

    private fun refuse(run: JobContext, claimed: Outcome.Failure<CoordinationFailure>): Nothing {
        val failure = claimed.failure
        signals.send(JobsEvent.Unclaimed(id = run.id, scheduledAt = run.scheduledAt, failure = failure))
        throw RunRefusedException("The coordination did not grant the run: $failure")
    }
}
