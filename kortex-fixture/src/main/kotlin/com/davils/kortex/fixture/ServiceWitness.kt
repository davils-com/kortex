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

package com.davils.kortex.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.Health
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.extension.ServiceExtensions
import com.davils.kortex.core.extension.serviceExtensions
import kotlinx.coroutines.CompletableDeferred

public class ServiceWitness {
    private val seen: CompletableDeferred<ServiceExtensions> = CompletableDeferred()

    public fun installIn(host: HostBuilder) {
        val addon = createAddon(id = "com.davils.kortex.fixture.extensions") {
            val extensions = serviceExtensions()
            start { val _ = seen.complete(extensions.get()) }
        }
        host.install(addon)
    }

    public suspend fun health(name: String): Health {
        val contribution = seen.await().healthIndicators.single { found -> found.name == name }
        return contribution.indicator.check()
    }

    public suspend fun coordination(): Coordination = checkNotNull(seen.await().coordination) { "Nothing coordinates" }
}
