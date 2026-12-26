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

package com.davils.kortex.addon.authservice.internal.passkey

import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.hexToByteString

class PasskeyKeysTest : FunSpec({
    context("the key of a passkey") {
        test("is refused when it is no key, of another kind or without its numbers") {
            val keys = PasskeyKeys(Crypto())
            listOf(
                "",
                "01",
                "a0",
                "a3010103262001",
                "a3010203262002",
                "a3010203262001",
                "a5010203262001216161226162",
                "a4010303390100204101214101",
            ).forEach { encoded -> keys.read(encoded.hexToByteString()) shouldBe null }
        }
    }
})
