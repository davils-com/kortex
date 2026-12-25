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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

private val fair: Duration = 250.milliseconds

private fun isSilentAfter(
    wait: Duration,
    cancellation: CancellationException?,
    isSourceDue: Boolean = false,
): Boolean {
    val call = Job()
    cancellation?.let(call::cancel)
    val time = TestTimeSource()
    val transfer = Transfer(time)
    transfer.moved(isSourceDue)
    time += wait
    return isSilenced(call, transfer)
}

private suspend fun expired(): CancellationException {
    val expiry = shouldThrow<TimeoutCancellationException> { withTimeout(1.milliseconds) { awaitCancellation() } }
    return CancellationException("The call was cancelled", expiry)
}

class SilenceTest : FunSpec({
    context("a cancelled call without an answer") {
        test("speaks against the endpoint when its time expired after a fair wait") {
            isSilentAfter(wait = fair, cancellation = expired()) shouldBe true
            val limit = HttpRequestTimeoutException(url = "https://payments", timeoutMillis = 1L)
            isSilentAfter(wait = fair, cancellation = CancellationException("Timed out", limit)) shouldBe true
        }

        test("says nothing about the endpoint after a shorter wait") {
            isSilentAfter(wait = fair - 1.milliseconds, cancellation = expired()) shouldBe false
        }

        test("says nothing about the endpoint when the caller gave up for another reason") {
            isSilentAfter(wait = fair * 2, cancellation = CancellationException("Not needed anymore")) shouldBe false
            isSilentAfter(wait = fair * 2, cancellation = null) shouldBe false
        }

        test("says nothing about the endpoint while the body of the call did not come") {
            isSilentAfter(wait = fair * 2, cancellation = expired(), isSourceDue = true) shouldBe false
        }
    }
})
