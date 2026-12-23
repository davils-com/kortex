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

package com.davils.kortex.network.client.internal

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kortex.network.client.Discovery
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.Target

internal class Resolution(private val targets: Map<String, Target>, private val discovery: Discovery?) : Discovery {
    override val zone: String? get() = isolated { discovery?.zone }.getOrNull()

    override val cell: String? get() = isolated { discovery?.cell }.getOrNull()

    override val region: String? get() = isolated { discovery?.region }.getOrNull()

    override suspend fun endpoints(service: String): List<Endpoint> {
        val static = targets[service]?.endpoints.orEmpty()
        val source = discovery ?: return static
        val found = attempted { source.endpoints(service) }.getOrNull()
        return found.orEmpty().ifEmpty { static }
    }
}
