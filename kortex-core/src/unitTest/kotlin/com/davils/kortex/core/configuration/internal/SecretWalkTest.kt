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

package com.davils.kortex.core.configuration.internal

import com.davils.konfig.core.secret.Secret
import com.davils.kortex.core.configuration.internal.fixture.Partner
import com.davils.kortex.core.configuration.internal.fixture.Partners
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "acme"

private val FIRST: Secret = Secret("first")

class SecretWalkTest : FunSpec({
    context("the secrets of a model") {
        test("are found at every depth with the place konfig gives them") {
            val named = Partner(name = NAME, key = FIRST)
            val model = Partners(
                signingKey = Secret("second"),
                byName = mapOf(NAME to named, "open" to Partner(name = "open", key = null)),
                listed = listOf(Partner(name = "none", key = null), named),
            )
            val found = SecretWalk.secretsOf(Partners.serializer(), model)
            found.mapKeys { (pointer, _) -> pointer.text } shouldBe mapOf(
                "/signingKey" to Secret("second"),
                "/byName/$NAME/key" to FIRST,
                "/listed/1/key" to FIRST,
            )
        }
    }
})
