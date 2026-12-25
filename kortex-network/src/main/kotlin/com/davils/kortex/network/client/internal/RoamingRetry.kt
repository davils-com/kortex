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

import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.retry.RetryInterval
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext

private val currentTried: ThreadLocal<Tried?> = ThreadLocal()

internal fun roamingInterval(interval: RetryInterval): RetryInterval = RetryInterval { attempt, failure, result ->
    val isRoomElsewhere = currentTried.get()?.isRoomElsewhere == true
    interval.takeUnless { isRoomElsewhere }?.delayBefore(attempt, failure, result)
}

internal class RoamingRetry(private val retry: Stage) : Stage by retry {
    override suspend fun <T> execute(block: suspend () -> T): T {
        val tried = Tried()
        return withContext(tried + currentTried.asContextElement(tried)) { retry.execute(block) }
    }

    override fun toString(): String = "RoamingRetry($retry)"
}
