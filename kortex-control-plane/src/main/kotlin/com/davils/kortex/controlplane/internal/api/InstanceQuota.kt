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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance

internal class InstanceQuota(
    private val cache: Cache<ControlPlaneInstance>,
    private val maxPerService: Int,
    private val maxInstances: Int = RegistryLimits.MAX_INSTANCES,
    private val report: (ControlPlaneEvent) -> Unit,
) {
    @Volatile
    private var reported: String = ""

    fun isExhausted(service: String): Boolean {
        val known = cache.snapshot.items
        val isFull = known.size >= maxInstances
        val isExhausted = isFull || known.values.count { instance -> instance.spec.service == service } >= maxPerService
        if (isExhausted) reportOnce(service)
        if (!isExhausted && reported == service) reported = ""
        return isExhausted
    }

    private fun reportOnce(service: String) {
        if (reported == service) return
        reported = service
        report(ControlPlaneEvent.InstanceLimitReached(service = service, limit = maxPerService))
    }
}
