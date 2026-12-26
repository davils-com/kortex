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

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.addon.job.JobRefusal
import com.davils.kortex.addon.job.JobStatus
import com.davils.kortex.addon.job.JobTuningModel
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kron.core.JobId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val ledger: JobId = JobId("ledger")
private val due: Instant = Instant.parse("2026-01-01T00:00:00Z")

private val texts: List<Triple<JobsEvent, LogLevel, String>> = listOf(
    Triple(JobsEvent.LeadershipChanged(isLeading = true), LogLevel.Info, "LeadershipChanged(isLeading=true)"),
    Triple(JobsEvent.CampaignFailed("jobs"), LogLevel.Error, "CampaignFailed(lease=jobs)"),
    Triple(JobsEvent.Taken(ledger, due), LogLevel.Info, "Taken(id=ledger, scheduledAt=$due)"),
    Triple(
        JobsEvent.Unclaimed(id = ledger, scheduledAt = due, failure = CoordinationFailure.Fenced),
        LogLevel.Error,
        "Unclaimed(id=ledger, scheduledAt=$due, failure=Fenced)",
    ),
    Triple(
        JobsEvent.Delayed(id = ledger, scheduledAt = due, waited = 9.seconds),
        LogLevel.Error,
        "Delayed(id=ledger, scheduledAt=$due, waited=9s)",
    ),
    Triple(
        JobsEvent.StateFailed(id = ledger, operation = "decode", failure = null),
        LogLevel.Error,
        "StateFailed(id=ledger, operation=decode, failure=none)",
    ),
    Triple(
        JobsEvent.StateFailed(id = ledger, operation = "save", failure = CoordinationFailure.Denied),
        LogLevel.Error,
        "StateFailed(id=ledger, operation=save, failure=Denied)",
    ),
    Triple(JobsEvent.Refused(ledger, JobRefusal.Full), LogLevel.Error, "Refused(id=ledger, refusal=Full)"),
    Triple(
        JobsEvent.Tuned(ledger, JobTuningModel()),
        LogLevel.Info,
        "Tuned(id=ledger, tuning=${JobTuningModel()})",
    ),
    Triple(JobsEvent.Unmatched("absent"), LogLevel.Warn, "Unmatched(name=absent)"),
    Triple(JobsEvent.ClockJumped(9.seconds), LogLevel.Warn, "ClockJumped(delta=9s)"),
    Triple(JobsEvent.Interrupted(9.seconds), LogLevel.Warn, "Interrupted(timeout=9s)"),
)

class JobsLogsTest : FunSpec({
    context("the events of the addon") {
        test("show themselves and have a record of their level") {
            val logger = RecordingLogger()
            texts.forEach { (event, _, _) -> logger.log(event) }
            texts.map { (event, _, _) -> "$event" } shouldBe texts.map { (_, _, text) -> text }
            logger.records.map { record -> record.level } shouldBe texts.map { (_, level, _) -> level }
        }
    }

    context("the states and the refusals of a job") {
        test("show themselves") {
            val states = listOf(
                JobStatus.Waiting(due),
                JobStatus.Pending,
                JobStatus.Running,
                JobStatus.Paused,
                JobStatus.Disabled,
                JobStatus.Standby,
                JobStatus.Completed,
            )
            states.joinToString() shouldBe
                "Waiting($due), Pending, Running, Paused, Disabled, Standby, Completed"
            (states.first() == Any()) shouldBe false
            states.first().hashCode() shouldBe JobStatus.Waiting(due).hashCode()
            val refusals = listOf(
                JobRefusal.Unknown,
                JobRefusal.Duplicate,
                JobRefusal.Full,
                JobRefusal.Closed,
                JobRefusal.Disabled,
                JobRefusal.Standby,
                JobRefusal.Completed,
                JobRefusal.Uncoordinated,
            )
            refusals.joinToString() shouldBe
                "Unknown, Duplicate, Full, Closed, Disabled, Standby, Completed, Uncoordinated"
        }
    }
})
