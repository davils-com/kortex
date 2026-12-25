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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val patience: Duration = 5.seconds

internal suspend fun <T> EtcdClient.revokedUnless(lease: Long, isKept: (T) -> Boolean, write: suspend () -> T): T {
    var isHeld = false
    try {
        val written = write()
        isHeld = isKept(written)
        return written
    } finally {
        if (!isHeld) {
            withContext(NonCancellable) { withTimeoutOrNull(patience) { attempt { leases.revoke(lease) } } }
        }
    }
}
