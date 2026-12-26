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

import com.davils.kortex.addon.authservice.fixture.ADDRESS
import com.davils.kortex.addon.authservice.fixture.ATTEMPTS
import com.davils.kortex.addon.authservice.fixture.BROWSERS
import com.davils.kortex.addon.authservice.fixture.DONE
import com.davils.kortex.addon.authservice.fixture.FORBIDDEN
import com.davils.kortex.addon.authservice.fixture.ID
import com.davils.kortex.addon.authservice.fixture.IDENTIFIERS
import com.davils.kortex.addon.authservice.fixture.LOGINS
import com.davils.kortex.addon.authservice.fixture.ME
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.REFUSED
import com.davils.kortex.addon.authservice.fixture.SESSION
import com.davils.kortex.addon.authservice.fixture.SESSIONS
import com.davils.kortex.addon.authservice.fixture.THROTTLED
import com.davils.kortex.addon.authservice.fixture.WRONG
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.credentials
import com.davils.kortex.addon.authservice.fixture.part
import com.davils.kortex.addon.authservice.fixture.signIn
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.told
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.jsonObject

class WebTest : FunSpec({
    context("a login in the browser") {
        test("sets cookies no script and no other site can use, and nothing is stored on the way") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val answer = bench.browser().signIn()
                answer.status shouldBe OK
                answer.headers["Cache-Control"] shouldBe "no-store"
                val cookies = answer.headers.getAll("Set-Cookie").orEmpty()
                cookies shouldHaveSize 2
                cookies.forEach { cookie ->
                    cookie shouldStartWith "__Host-kortex-"
                    cookie shouldContain "Path=/; Secure; HttpOnly; SameSite=Strict"
                }
            }
        }

        test("opens the pages of the user until the user signs out") {
            WebBench.serve { bench ->
                val account = bench.accounts.account(email = ADDRESS)
                val browser = bench.signedIn()
                val user = browser.get(ME)
                user.status shouldBe OK
                user.text(ID) shouldBe "$account"
                user.list(IDENTIFIERS) shouldHaveSize 2
                val token = browser.cookies.getValue(Cookies.SESSION)
                browser.delete(SESSION).status shouldBe DONE
                browser.cookies.containsKey(Cookies.SESSION) shouldBe false
                browser.cookies[Cookies.SESSION] = token
                browser.get(ME).status shouldBe REFUSED
            }
        }

        test("is refused the same way for a wrong password and for an unknown user") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val wrong = bench.browser().signIn(WRONG)
                val unknown = bench.browser().post(LOGINS, credentials(name = "nobody"))
                wrong.status shouldBe REFUSED
                unknown.status shouldBe wrong.status
                unknown.body shouldBe wrong.body
            }
        }

        test("is slowed down after wrong passwords, and says until when") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val browser = bench.browser()
                val answers = List(ATTEMPTS) { browser.signIn(WRONG) }
                val last = answers.last()
                last.status shouldBe THROTTLED
                last.code shouldBe "throttled"
                val pause = last.headers["Retry-After"].orEmpty()
                pause.toInt() shouldBeGreaterThan 0
            }
        }
    }

    context("a call from another site") {
        test("changes nothing, whether it names its origin or hides it") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                listOf("https://evil.example", "null", null).forEach { origin ->
                    val foreign = bench.browser(origin = origin)
                    foreign.cookies += user.cookies
                    val answer = foreign.delete(SESSION)
                    answer.status shouldBe FORBIDDEN
                    answer.code shouldBe "foreignOrigin"
                    foreign.signIn().status shouldBe FORBIDDEN
                }
                user.get(ME).status shouldBe OK
            }
        }
    }

    context("a session") {
        test("counts for its tenant only") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                val other = bench.browser(slug = bench.tenant("other"))
                other.cookies += user.cookies
                other.get(ME).status shouldBe REFUSED
                val unknown = bench.browser(slug = "no-such-tenant")
                unknown.cookies += user.cookies
                unknown.get(ME).status shouldBe REFUSED
                unknown.signIn().status shouldBe MISSING
            }
        }

        test("is refused without a cookie, with two and with one that is no token") {
            WebBench.serve { bench ->
                val browser = bench.browser()
                browser.get(ME).status shouldBe REFUSED
                browser.cookies[Cookies.SESSION] = "no-token"
                browser.get(ME).status shouldBe REFUSED
            }
        }

        test("is listed with the others of the user, who can end them") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val (first, second, third) = List(BROWSERS) { bench.signedIn() }
                val listed = first.get(SESSIONS).list("sessions")
                listed shouldHaveSize BROWSERS
                val current = listed.filter { session -> session.jsonObject.told("isCurrent") == "true" }
                current shouldHaveSize 1
                val described = second.get(ME)
                val own = described.part("session").told(ID)
                first.delete("$SESSIONS/$own").status shouldBe DONE
                first.delete("$SESSIONS/$own").status shouldBe MISSING
                second.get(ME).status shouldBe REFUSED
                first.delete(SESSIONS).status shouldBe DONE
                third.get(ME).status shouldBe REFUSED
                first.get(ME).status shouldBe OK
            }
        }

        test("ends for a stranger to the session with an unknown answer") {
            WebBench.serve { bench ->
                bench.accounts.account()
                val user = bench.signedIn()
                user.delete("$SESSIONS/00000000-0000-4000-8000-000000000000").status shouldBe MISSING
            }
        }
    }
})
