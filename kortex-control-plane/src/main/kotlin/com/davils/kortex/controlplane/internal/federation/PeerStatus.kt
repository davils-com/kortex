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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kortex.controlplane.TrustBundleRefusal
import kotlin.time.ComparableTimeMark

internal class PeerStatus {
    @Volatile
    var refusal: TrustBundleRefusal? = null

    @Volatile
    var isAsked: Boolean = false

    @Volatile
    var isConnected: Boolean = false

    @Volatile
    var isLimited: Boolean = false

    @Volatile
    var heard: ComparableTimeMark? = null

    val isFailing: Boolean
        get() {
            val isRefused = refusal != null && refusal != TrustBundleRefusal.Unreachable
            val isIncomplete = !isConnected || isLimited
            val isShort = isAsked && isIncomplete
            return isRefused || isShort
        }
}
