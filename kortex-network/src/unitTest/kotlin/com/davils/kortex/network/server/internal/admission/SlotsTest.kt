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

package com.davils.kortex.network.server.internal.admission

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

class SlotsTest : FunSpec({
    context("taking a slot") {
        test("hands out as many slots as it holds and refuses the next") {
            val slots = Slots(capacity = 2)
            slots.tryTake().shouldNotBeNull()
            slots.tryTake().shouldNotBeNull()
            slots.tryTake().shouldBeNull()
            slots.inUse shouldBe 2
        }

        test("gets a slot back once, whether the call completes or is released") {
            val slots = Slots(capacity = 1)
            val completed = slots.tryTake().shouldNotBeNull()
            completed.complete(handlerDuration = Duration.ZERO, status = 200)
            completed.release()
            slots.inUse shouldBe 0
            val released = slots.tryTake().shouldNotBeNull()
            released.release()
            released.complete(handlerDuration = Duration.ZERO, status = 200)
            slots.inUse shouldBe 0
        }
    }
})
