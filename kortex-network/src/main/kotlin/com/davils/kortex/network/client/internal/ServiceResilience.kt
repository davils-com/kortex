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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.client.retry.CallProtection
import com.davils.kapi.runtime.client.retry.CallRetry
import com.davils.kapi.runtime.client.retry.CallThrottle
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.backoff.exponential
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.core.backoff.proportional
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.core.filter.ResultFilter
import com.davils.kontinuity.policy.Policy
import com.davils.kontinuity.policy.resilience
import com.davils.kontinuity.retry.Retry
import com.davils.kontinuity.retry.RetryBudget
import com.davils.kontinuity.retry.retry
import com.davils.kontinuity.retry.retryBudget
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.network.client.Resilience
import kotlinx.coroutines.currentCoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class ServiceResilience(service: String, settings: Resilience, context: AddonContext) {
    private val environment: Environment = environment {
        timeSource = context.timeSource
        tracer = context.tracer
        entropy(context.entropy)
        meters(context.meters)
        events(context.events)
        scope(context.scope)
    }

    val budget: RetryBudget = retryBudget(environment) {
        ratio = settings.retryRatio
        minRetriesPerSecond = settings.minRetriesPerSecond
        window = settings.retryWindow
    }

    val throttle: CallThrottle = CallProtection.throttle(
        name = "kortex-client-throttle-$service",
        multiplier = settings.throttleMultiplier,
        window = settings.throttleWindow,
        isRejection = ::isRefusal,
        environment = environment,
    )

    private val maximumAttempts: Int = settings.maxAttempts

    private val clock: Clock = context.clock

    val resilience: Policy = policyOf(
        name = "kortex-client-$service",
        retry = retryOf(name = "kortex-client-retry-$service", retried = retryable),
    )

    val handledOnce: Policy = policyOf(
        name = "kortex-client-once-$service",
        retry = retryOf(name = "kortex-client-once-retry-$service", retried = unhandled),
    )

    val protection: Policy = resilience(name = "kortex-client-protection-$service", environment = environment) {
        stage(throttle)
    }

    private fun retryOf(name: String, retried: ResultFilter): Retry = retry(name = name, environment = environment) {
        maxAttempts = maximumAttempts
        backoff = exponential(initial = INITIAL_BACKOFF, maximum = MAX_BACKOFF).jittered(proportional())
        budget = this@ServiceResilience.budget
        remaining = ::remaining
        results = retried
        interval = roamingInterval(CallRetry.interval(maximum = MAX_SERVER_DELAY, clock = clock))
    }

    private fun policyOf(name: String, retry: Retry): Policy = resilience(name = name, environment = environment) {
        stage(RoamingRetry(retry))
    }

    private companion object {
        private val INITIAL_BACKOFF: Duration = 200.milliseconds
        private val MAX_BACKOFF: Duration = 10.seconds
        private val MAX_SERVER_DELAY: Duration = 1.minutes

        private suspend fun remaining(): Duration? = currentCoroutineContext()[CallDeadline]?.remaining
    }
}
