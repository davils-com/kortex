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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val FIRST: Long = 0L
private const val SECOND: Long = 1L
private val limit: Duration = 10.seconds

class ConnectionHealthTest : FunSpec({
    context("the connection to an endpoint") {
        test("is dead once calls over it stayed silent for the whole limit") {
            val time = TestTimeSource()
            val health = ConnectionHealth(time)
            health.answered(FIRST)
            time += limit
            val first = time.markNow()
            time += 4.seconds
            health.isDead(over = FIRST, sent = first, limit = limit) shouldBe false
            val second = time.markNow()
            time += 6.seconds
            health.isDead(over = FIRST, sent = second, limit = limit) shouldBe true
        }

        test("is alive while it answers other calls") {
            val time = TestTimeSource()
            val health = ConnectionHealth(time)
            health.answered(FIRST)
            val slow = time.markNow()
            time += 9.seconds
            health.answered(FIRST)
            time += 1.seconds
            health.isDead(over = FIRST, sent = slow, limit = limit) shouldBe false
        }

        test("is not judged before it answered at all") {
            val time = TestTimeSource()
            val health = ConnectionHealth(time)
            val sent = time.markNow()
            time += limit
            health.isDead(over = FIRST, sent = sent, limit = limit) shouldBe false
            health.answered(FIRST)
            time += limit
            health.isDead(over = SECOND, sent = sent, limit = limit) shouldBe false
        }
    }
})
