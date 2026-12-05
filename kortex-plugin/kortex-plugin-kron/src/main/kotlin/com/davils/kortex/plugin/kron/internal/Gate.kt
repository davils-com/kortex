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

import com.davils.kortex.core.tuning.Tunable
import com.davils.kortex.plugin.kron.SchedulingEvent
import com.davils.kortex.plugin.kron.SchedulingModel
import com.davils.kortex.plugin.kron.SkipReason
import com.davils.kron.core.JobContext
import com.davils.kron.core.JobId

internal class Gate(private val tuned: Tunable<SchedulingModel>, private val announcer: Announcer) {
    fun gated(id: JobId, action: suspend JobContext.() -> Unit): suspend JobContext.() -> Unit = {
        val isPaused = id.value in tuned.value.value.paused
        if (!isPaused) action(this)
        if (isPaused) announcer.announce(SchedulingEvent.Skipped(id, scheduledAt, SkipReason.PAUSED))
    }
}
