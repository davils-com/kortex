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

import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.retry.RetryInterval
import com.davils.kontinuity.retry.retry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val REFUSED: String = "refused"
private const val SERVED: String = "served"

private val asked: Duration = 30.seconds
private val short: Duration = 200.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun waitedFor(scope: TestScope, isRoomElsewhere: Boolean): Long {
    val environment = environment { timeSource = scope.testTimeSource }
    val retry = retry(name = "test", environment = environment) {
        backoff = fixed(short)
        results { failIf<String> { answer -> answer == REFUSED } }
        interval = roamingInterval(RetryInterval { _, _, _ -> asked })
    }
    var calls = 0
    val answer = RoamingRetry(retry).execute {
        checkNotNull(currentCoroutineContext()[Tried]).isRoomElsewhere = isRoomElsewhere
        calls += 1
        REFUSED.takeIf { calls == 1 } ?: SERVED
    }
    answer shouldBe SERVED
    return scope.currentTime
}

class RoamingRetryTest : FunSpec({
    context("the pause before a call is sent again") {
        test("is the one the refusing endpoint asked for only when no other endpoint has room") {
            runTest { waitedFor(this, isRoomElsewhere = false) shouldBe asked.inWholeMilliseconds }
            runTest { waitedFor(this, isRoomElsewhere = true) shouldBe short.inWholeMilliseconds }
        }

        test("is the one that was asked for when nothing is known of the endpoints") {
            val interval = roamingInterval(RetryInterval { _, _, _ -> asked })
            interval.delayBefore(1, null, null) shouldBe asked
        }
    }
})
