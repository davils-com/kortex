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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kore.core.failure.attempted
import com.davils.kortex.controlplane.ControlPlaneEvent
import java.util.concurrent.ConcurrentHashMap

internal class Faults(private val report: (ControlPlaneEvent) -> Unit = {}) {
    private val faulty: MutableSet<Pair<String, String?>> = ConcurrentHashMap.newKeySet()

    suspend fun contained(work: String, subject: String? = null, block: suspend () -> Unit): Boolean {
        val isDone = attempted { block() }.isSuccess
        val part = work to subject
        val isNew = !isDone && faulty.add(part)
        if (isNew) report(ControlPlaneEvent.LeaderWorkFailed(work = work, subject = subject))
        if (isDone) faulty.remove(part)
        return isDone
    }

    fun forgotten() {
        faulty.clear()
    }
}
