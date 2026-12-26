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

package com.davils.kortex.addon.authservice.internal.throttle

import com.davils.kortex.addon.authservice.AuthThrottleModel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val messagePause: Duration = 10.minutes
private val longestMessagePause: Duration = 30.minutes

internal class ThrottleRule(val free: Int, val drain: Duration, val pause: Duration, val longest: Duration) {
    companion object {
        private val standard: AuthThrottleModel = AuthThrottleModel()

        val account: ThrottleRule = accountOf(standard)
        val network: ThrottleRule = networkOf(standard)
        val message: ThrottleRule = messageOf(standard)

        fun accountOf(model: AuthThrottleModel): ThrottleRule = ThrottleRule(
            free = model.attempts,
            drain = model.recoveryTime,
            pause = model.pause,
            longest = model.longestPause,
        )

        fun networkOf(model: AuthThrottleModel): ThrottleRule = ThrottleRule(
            free = model.networkAttempts,
            drain = model.networkRecoveryTime,
            pause = model.pause,
            longest = model.longestPause,
        )

        fun messageOf(model: AuthThrottleModel): ThrottleRule = ThrottleRule(
            free = model.messages,
            drain = model.messageRecoveryTime,
            pause = messagePause,
            longest = longestMessagePause,
        )
    }
}
