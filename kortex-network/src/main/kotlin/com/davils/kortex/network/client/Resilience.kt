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

package com.davils.kortex.network.client

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * How the calls to one service are retried and throttled, shared by every client of that service in the process.
 *
 * A call is tried at most [maxAttempts] times. A retry is made only while the budget of the service allows it: every
 * first attempt adds [retryRatio] of a retry over [retryWindow], and [minRetriesPerSecond] are always allowed, so that
 * retries never multiply the load of a service that is already failing. No retry is made when the deadline of the
 * call would pass before it, and a call refused with `kortex-rejection: deadline` is never retried. A call that is
 * idempotent, or carries an idempotency key, is retried after a transient failure; one that is neither is retried
 * only after a refusal with `kortex-rejection: overload` or `drain`, which proves that no handler saw it, and only
 * while its body can be sent again.
 *
 * The calls are throttled by the client itself once the service refuses many of them: with the requests and the
 * accepted calls of the last [throttleWindow], a call is refused locally with the probability
 * `(requests - throttleMultiplier × accepts) / (requests + 1)`. Answers 429 and 503 and every `kortex-rejection`
 * count as refusals. A `critical-plus` call is never refused locally.
 *
 * Immutable and thread-safe.
 *
 * @property maxAttempts the most attempts of a call, the first one included.
 * @property retryRatio the retries one first attempt earns.
 * @property minRetriesPerSecond the retries always allowed.
 * @property retryWindow the time over which the budget counts.
 * @property throttleMultiplier how many more requests than accepted calls are made before the client throttles.
 * @property throttleWindow the time over which the throttle counts.
 * @since 1.0.0
 */
public class Resilience internal constructor(
    public val maxAttempts: Int,
    public val retryRatio: Double,
    public val minRetriesPerSecond: Double,
    public val retryWindow: Duration,
    public val throttleMultiplier: Double,
    public val throttleWindow: Duration,
) : Validatable {
    private val facts: List<Any>
        get() = listOf(maxAttempts, retryRatio, minRetriesPerSecond, retryWindow, throttleMultiplier, throttleWindow)

    override fun ValidationScope.validate() {
        if (maxAttempts !in 1..ResilienceBuilder.MAX_ATTEMPTS) {
            fail(::maxAttempts, "must be between 1 and ${ResilienceBuilder.MAX_ATTEMPTS}", ViolationCodes.OUT_OF_RANGE)
        }
        if (retryRatio !in 0.0..ResilienceBuilder.MAX_RETRY_RATIO) {
            fail(
                ::retryRatio,
                "must be between 0 and ${ResilienceBuilder.MAX_RETRY_RATIO}",
                ViolationCodes.OUT_OF_RANGE,
            )
        }
        if (minRetriesPerSecond !in 0.0..ResilienceBuilder.MAX_RETRIES_PER_SECOND) {
            fail(::minRetriesPerSecond, RATE_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        if (retryWindow !in ResilienceBuilder.MIN_WINDOW..ResilienceBuilder.MAX_WINDOW) {
            fail(::retryWindow, WINDOW_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        if (throttleMultiplier !in ResilienceBuilder.MIN_MULTIPLIER..ResilienceBuilder.MAX_MULTIPLIER) {
            fail(::throttleMultiplier, MULTIPLIER_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        if (throttleWindow !in ResilienceBuilder.MIN_WINDOW..ResilienceBuilder.MAX_WINDOW) {
            fail(::throttleWindow, WINDOW_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
    }

    override fun equals(other: Any?): Boolean = other is Resilience && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "Resilience(maxAttempts=$maxAttempts, retryRatio=$retryRatio, minRetriesPerSecond=$minRetriesPerSecond, " +
            "retryWindow=$retryWindow, throttleMultiplier=$throttleMultiplier, throttleWindow=$throttleWindow)"

    internal companion object {
        private const val RATE_MESSAGE: String = "must be between 0 and ${ResilienceBuilder.MAX_RETRIES_PER_SECOND}"
        private const val WINDOW_MESSAGE: String = "must be between a second and an hour"
        private const val MULTIPLIER_MESSAGE: String =
            "must be between ${ResilienceBuilder.MIN_MULTIPLIER} and ${ResilienceBuilder.MAX_MULTIPLIER}"

        val DEFAULT: Resilience = Resilience(
            maxAttempts = ResilienceBuilder.DEFAULT_MAX_ATTEMPTS,
            retryRatio = ResilienceBuilder.DEFAULT_RETRY_RATIO,
            minRetriesPerSecond = ResilienceBuilder.DEFAULT_MIN_RETRIES_PER_SECOND,
            retryWindow = ResilienceBuilder.DEFAULT_RETRY_WINDOW,
            throttleMultiplier = ResilienceBuilder.DEFAULT_MULTIPLIER,
            throttleWindow = ResilienceBuilder.DEFAULT_THROTTLE_WINDOW,
        )
    }
}
