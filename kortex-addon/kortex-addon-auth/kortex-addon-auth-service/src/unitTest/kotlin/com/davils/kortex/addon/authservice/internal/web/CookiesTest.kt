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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun read(vararg headers: String): String? {
    val found = Cookies.read(headers.toList(), Cookies.SESSION)
    return found?.reveal { text -> text.concatToString() }
}

class CookiesTest : FunSpec({
    context("the cookies of a browser") {
        test("are read by their whole name") {
            read("a=b; ${Cookies.SESSION}=one; c=d") shouldBe "one"
            read("a=b", "${Cookies.SESSION}=one") shouldBe "one"
            read("x${Cookies.SESSION}=one") shouldBe null
            read() shouldBe null
        }

        test("count for nothing when they are empty or there are two") {
            read("${Cookies.SESSION}=") shouldBe null
            read("${Cookies.SESSION}=one; ${Cookies.SESSION}=two") shouldBe null
        }

        test("stay in the browser and end with it, unless it is remembered") {
            val token = SecretText.of("one")
            val flags = "Path=/; Secure; HttpOnly; SameSite=Strict"
            Cookies.session(token) shouldBe "__Host-kortex-session=one; $flags"
            Cookies.device(token) shouldBe "__Host-kortex-device=one; Max-Age=31536000; $flags"
            Cookies.noSession shouldBe "__Host-kortex-session=; Max-Age=0; $flags"
        }
    }
})
