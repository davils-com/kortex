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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds

private const val LEASE: String = "reports.nightly"
private const val HOLDER: String = "reports-0"

class CoordinationNamesTest : FunSpec({
    context("the names of a coordination") {
        test("let a campaign lead only with a lease, a holder and a time to live in range") {
            val shortest = CoordinationNames.ttls.start
            val longest = CoordinationNames.ttls.endInclusive
            listOf(shortest, longest).forEach { ttl ->
                CoordinationNames.isCampaign(lease = LEASE, holder = HOLDER, ttl = ttl) shouldBe true
            }
            listOf(shortest - 1.milliseconds, longest + 1.milliseconds).forEach { ttl ->
                CoordinationNames.isCampaign(lease = LEASE, holder = HOLDER, ttl = ttl) shouldBe false
            }
            CoordinationNames.isCampaign(lease = "Reports", holder = HOLDER, ttl = shortest) shouldBe false
            CoordinationNames.isCampaign(lease = LEASE, holder = "reports 0", ttl = shortest) shouldBe false
        }

        test("tell a key from a lease by its underscore") {
            CoordinationNames.isKey("booking_7") shouldBe true
            CoordinationNames.isLease("booking_7") shouldBe false
            CoordinationNames.isKey("") shouldBe false
        }
    }
})
