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

package com.davils.kortex.addon.authservice.fixture

import com.davils.krypt.primitive.Crypto
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

internal suspend fun AuthService.signedUp(post: Post, address: String = ADDRESS): Browser {
    val browser = browser()
    val before = post.sent.size
    browser.post(REGISTRATIONS, sent(EMAIL to address, PHRASE_FIELD to PASSWORD))
    eventually(20.seconds) { post.sent.size shouldBe before + 1 }
    val token = checkNotNull(post.sent.last().token).reveal { text -> text.concatToString() }
    browser.post("$REGISTRATIONS/verification", sent(TOKEN to token, PHRASE_FIELD to PASSWORD))
    browser.post(LOGINS, credentials(name = address)).shouldBeSignedIn()
    return browser
}

internal suspend fun AuthService.proven(browser: Browser, address: String = ADDRESS): Browser {
    val key = SoftKey.generate(Crypto())
    browser.addPasskey(key).status shouldBe OK
    val strong = browser()
    val needed = strong.post(LOGINS, credentials(name = address))
    val signed = assertion(key, needed.part(PASSKEY))
    val form = with(fields = sent(ATTEMPT to needed.text(ATTEMPT)), name = PASSKEY, value = signed)
    strong.post(FACTOR, form).shouldBeSignedIn()
    return strong
}
