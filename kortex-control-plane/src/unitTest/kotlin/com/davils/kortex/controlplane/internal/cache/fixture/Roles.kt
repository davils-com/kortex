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

package com.davils.kortex.controlplane.internal.cache.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal fun named(name: String): ControlPlaneRole = roleOf(name, ControlPlaneKind.ROLES, ControlPlaneVerb.GET)

internal suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(20.seconds) {
        while (!condition()) delay(10.milliseconds)
    }
}

internal suspend fun Resources<ControlPlaneRole>.stored(name: String): ControlPlaneRole {
    val written = put(named(name))
    return checkNotNull(written.getOrNull())
}

internal fun Cache<ControlPlaneRole>.names(): Set<String> = snapshot.items.keys
