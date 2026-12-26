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

package com.davils.kortex.addon.redis

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.redis.fixture.Servers
import com.davils.kortex.addon.redis.fixture.TestRedis
import com.davils.kortex.testing.withTestService
import com.davils.kredis.commands.list.ListEnd
import com.davils.kredis.commands.list.Lists
import com.davils.kredis.core.command.Key
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private suspend fun isFinished(drain: Duration): Boolean {
    val tested = TestRedis(Servers.shared())
    val prepared = tested.prepared(tested.model())
    return coroutineScope {
        val waiting = withTestService(
            configure = { kaddon { tested.install(this, prepared) { drainTimeout = drain } } },
        ) { service ->
            val commands = checkNotNull(service.addon(Redis)).commands
            val popping = Lists.blockingPop(keys = listOf(Key.of("empty")), end = ListEnd.Left, timeout = 1.seconds)
            val running = async { commands.block(popping) }
            delay(300.milliseconds)
            running
        }
        waiting.await() is Outcome.Success
    }
}

class StopTest : FunSpec({
    context("the stop of a service") {
        test("lets a call in flight finish in the time it gets and ends it afterwards") {
            isFinished(drain = 5.seconds) shouldBe true
            isFinished(drain = Duration.ZERO) shouldBe false
        }
    }
})
