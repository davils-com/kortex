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

package com.davils.kortex.controlplane.fixture

import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(20.seconds) {
        while (!condition()) delay(10.milliseconds)
    }
}

internal suspend fun fenceOf(parts: Parts): Fence {
    val key = "/kortex/test/fence".encodeToByteString()
    val written = parts.client.kv.put(key = key, value = key)
    return Fence(key = key, revision = written.header.revision)
}
