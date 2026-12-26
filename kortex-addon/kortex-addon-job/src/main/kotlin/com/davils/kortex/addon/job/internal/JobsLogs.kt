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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.addon.job.JobsEvent

private const val JOB: String = "job"
private const val DUE: String = "scheduledAt"
private const val FAILURE: String = "failure"

internal fun Logger.log(event: JobsEvent) {
    when (event) {
        is JobsEvent.LeadershipChanged -> {
            info {
                field(name = "isLeading", value = event.isLeading)
                "The leadership over the exclusive jobs changed"
            }
        }

        is JobsEvent.CampaignFailed -> {
            error {
                field(name = "lease", value = event.lease)
                "The coordination refuses this instance, so that it never runs the exclusive jobs"
            }
        }

        is JobsEvent.Refused -> {
            error {
                field(name = JOB, value = event.id.value)
                field(name = "refusal", value = "${event.refusal}")
                "A job of another addon was refused"
            }
        }

        is JobsEvent.Tuned -> {
            info {
                field(name = JOB, value = event.id.value)
                field(name = "tuning", value = "${event.tuning}")
                "The configuration changed a job"
            }
        }

        is JobsEvent.Unmatched -> {
            warn {
                field(name = JOB, value = SafeText.text(event.name))
                "The configuration names a job that does not exist"
            }
        }

        is JobsEvent.ClockJumped -> {
            warn {
                field(name = "delta", value = "${event.delta}")
                "The clock jumped, the jobs were scheduled anew"
            }
        }

        is JobsEvent.Interrupted -> {
            warn {
                field(name = "timeout", value = "${event.timeout}")
                "Runs of jobs were cancelled while they were still in flight"
            }
        }

        is JobsEvent.Taken, is JobsEvent.Unclaimed, is JobsEvent.Delayed, is JobsEvent.StateFailed -> {
            logRun(event)
        }
    }
}

private fun Logger.logRun(event: JobsEvent) {
    if (event is JobsEvent.Taken) {
        info {
            field(name = JOB, value = event.id.value)
            field(name = DUE, value = event.scheduledAt.toString())
            "A run was claimed before and did not happen again"
        }
    }
    if (event is JobsEvent.Unclaimed) {
        error {
            field(name = JOB, value = event.id.value)
            field(name = DUE, value = event.scheduledAt.toString())
            field(name = FAILURE, value = "${event.failure}")
            "A run did not happen because the coordination did not grant it"
        }
    }
    if (event is JobsEvent.Delayed) {
        error {
            field(name = JOB, value = event.id.value)
            field(name = DUE, value = event.scheduledAt.toString())
            field(name = "waited", value = "${event.waited}")
            "A run did not happen because it had waited too long"
        }
    }
    if (event is JobsEvent.StateFailed) {
        error {
            field(name = JOB, value = event.id.value)
            field(name = "operation", value = event.operation)
            field(name = FAILURE, value = shown(event.failure))
            "The state of an exclusive job could not be read or kept"
        }
    }
}
