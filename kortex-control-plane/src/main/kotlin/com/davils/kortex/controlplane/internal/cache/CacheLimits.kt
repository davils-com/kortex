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

package com.davils.kortex.controlplane.internal.cache

import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class CacheLimits(
    val maxKeys: Int = RegistryLimits.MAX_LISTED,
    val maxHistory: Int = MAX_HISTORY,
    val maxHistoryBytes: Long = MAX_HISTORY_BYTES,
    val subscriberBuffer: Int = SUBSCRIBER_BUFFER,
    val maxSubscribers: Int = MAX_SUBSCRIBERS,
    val listWait: Duration = LIST_WAIT,
    val resyncDelay: Duration = RESYNC_DELAY,
    val bookmarkInterval: Duration = BOOKMARK_INTERVAL,
    val warmRevisions: Long = WARM_REVISIONS,
    val confirmInterval: Duration = CONFIRM_INTERVAL,
    val confirmWait: Duration = CONFIRM_WAIT,
    val maxUnconfirmed: Int = MAX_UNCONFIRMED,
) {
    companion object {
        const val MAX_HISTORY: Int = 4_096
        const val MAX_HISTORY_BYTES: Long = 16L * 1024L * 1024L
        const val SUBSCRIBER_BUFFER: Int = 256
        const val MAX_SUBSCRIBERS: Int = 20_000
        const val MAX_UNCONFIRMED: Int = 2
        const val WARM_REVISIONS: Long = 50_000L

        val LIST_WAIT: Duration = 3.seconds
        val RESYNC_DELAY: Duration = 1.seconds
        val BOOKMARK_INTERVAL: Duration = 10.seconds
        val CONFIRM_INTERVAL: Duration = 3.seconds
        val CONFIRM_WAIT: Duration = 3.seconds
    }
}
