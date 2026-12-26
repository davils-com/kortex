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

package com.davils.kortex.addon.authservice.internal.oauth

import com.davils.kortex.addon.authservice.internal.configuration.address
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AddressesTest : FunSpec({
    context("an address with parameters") {
        test("keeps the ones it has and leaves out what has no value") {
            val added = listOf("code" to "a b", "state" to null)
            val told = mapOf(
                "https://example.org/a" to "https://example.org/a?code=a+b",
                "https://example.org/a?b=c" to "https://example.org/a?b=c&code=a+b",
            )
            told.forEach { (address, whole) -> Addresses.with(address, added) shouldBe whole }
        }
    }
})
