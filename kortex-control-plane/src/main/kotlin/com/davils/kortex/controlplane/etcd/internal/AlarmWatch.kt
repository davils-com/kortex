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

package com.davils.kortex.controlplane.etcd.internal

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.etcd.EtcdEvent
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class AlarmWatch(
    private val client: EtcdClient,
    private val pause: Duration = PAUSE,
    private val report: (EtcdEvent) -> Unit,
) {
    suspend fun run(): Nothing {
        while (true) {
            val status = attempt { client.maintenance.status() }
            val reasons = status.getOrNull()?.errors.orEmpty()
            if (reasons.isNotEmpty()) report(EtcdEvent.AlarmRaised(reasons))
            delay(pause)
        }
    }

    companion object {
        val PAUSE: Duration = 1.minutes
    }
}
