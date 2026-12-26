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

package com.davils.kortex.addon.redis.internal

import com.davils.konnect.core.port.Port
import com.davils.kredis.core.endpoint.ServerAddress
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val OTHER: Int = 7_001

class AddressesTest : FunSpec({
    context("the address of a server") {
        test("has a host and a port, or the default one") {
            val other = Port(OTHER)
            val expected = mapOf(
                "redis.internal" to ServerAddress.DEFAULT_PORT,
                "redis.internal:7001" to other,
                "10.0.0.1:7001" to other,
                "::1" to ServerAddress.DEFAULT_PORT,
                "[::1]" to ServerAddress.DEFAULT_PORT,
                "[::1]:7001" to other,
            )
            expected.mapValues { (text, _) -> addressOf(text)?.port } shouldBe expected
            addressOf("redis.internal", other)?.port shouldBe other
        }

        test("is refused when a part of it is broken") {
            val broken = listOf("", ":7001", "a b", "a:", "a:0", "a:65536", "a:-1", "a:+1", "a:99999999999", "[::1")
            broken.mapNotNull { text -> addressOf(text) } shouldBe emptyList()
        }
    }
})
