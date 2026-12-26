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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.WebBench
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.fixture.signedIn
import com.davils.kortex.addon.authservice.fixture.tokensFor
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.tenant.NewTenant
import com.davils.kortex.addon.authservice.internal.tenant.TenantWalk
import com.davils.kortex.addon.authservice.internal.tenant.Tenants
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val WRONG: String = "not the phrase at all"
private const val SESSIONS: String = "sessions"
private const val ACCOUNTS: String = "accounts"
private const val ATTEMPTS: String = "attempts"
private const val THROTTLES: String = "throttles"
private val leftovers: List<String> = listOf("authorizations", "codes", "grants")
private const val MANY_ROWS: Long = 2_100
private const val MANY_TENANTS: Int = 101

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private suspend fun LoginBench.count(table: String): Long? {
    val counting = statement("select count(*) as n from kortex_auth.$table")
    return within { single(counting) { row -> row["n", SqlType.Int8] }.bind() }
}

private suspend fun LoginBench.clean() {
    Cleaning(database = tenants, clock = clock, auditTime = 90.days).clean() shouldBe true
}

class CleaningTest : FunSpec({
    context("the cleaning") {
        test("removes what has expired and keeps what is still in use") {
            bench { bench ->
                bench.account()
                bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val _ = bench.login(WRONG)
                val _ = bench.login(LoginBench.PHRASE, rules = rulesOf(isSecondFactorRequired = true))
                bench.clean()
                listOf(SESSIONS, ATTEMPTS, ACCOUNTS).forEach { table -> bench.count(table) shouldBe 1 }
                bench.clock.advance(20.minutes)
                bench.clean()
                bench.count(ATTEMPTS) shouldBe 0
                bench.count(SESSIONS) shouldBe 1
                bench.clock.advance(400.days)
                bench.clean()
                listOf(SESSIONS, "devices", THROTTLES).forEach { table -> bench.count(table) shouldBe 0 }
                bench.count(ACCOUNTS) shouldBe 1
            }
        }

        test("removes what the applications left behind") {
            WebBench.serve { web ->
                val bench = web.accounts
                bench.account()
                val app = web.register(shop())
                val browser = web.signedIn()
                app.tokensFor(browser)
                app.authorize().request()
                leftovers.forEach { table -> bench.count(table) shouldBe 1 }
                bench.clean()
                leftovers.forEach { table -> bench.count(table) shouldBe 1 }
                bench.clock.advance(40.days)
                bench.clean()
                leftovers.forEach { table -> bench.count(table) shouldBe 0 }
                bench.count("clients") shouldBe 1
            }
        }

        test("forgets a user who never confirmed the address") {
            bench { bench ->
                bench.account(state = AccountState.Unverified)
                bench.clean()
                bench.count(ACCOUNTS) shouldBe 1
                bench.clock.advance(2.days)
                bench.clean()
                bench.count(ACCOUNTS) shouldBe 0
            }
        }

        test("reaches every row and every tenant, however many there are") {
            bench { bench ->
                val filling = statement(
                    "insert into kortex_auth.throttles (tenant, scope, subject, failures, updated_at) " +
                        "select '${bench.tenantId}', 'network', decode(md5(n::text), 'hex'), 1, to_timestamp(0) " +
                        "from generate_series(1, $MANY_ROWS) n",
                )
                bench.within { execute(filling).bind() } shouldBe MANY_ROWS
                val added = bench.tenants.across {
                    repeat(MANY_TENANTS) { index ->
                        val tenant = NewTenant(id = Uuid.random(), slug = "t$index", name = "T")
                        Tenants(this).add(tenant, bench.clock.now())
                    }
                }
                added.orThrow()
                bench.clean()
                bench.count(THROTTLES) shouldBe 0
            }
        }

        test("shortens a long audit in one go") {
            bench { bench ->
                bench.execute(
                    "insert into kortex_auth.audit (tenant, id, at, action, outcome) " +
                        "select '${bench.tenantId}', gen_random_uuid(), to_timestamp(0), 'login', 'refused' " +
                        "from generate_series(1, $MANY_ROWS) n",
                )
                bench.clean()
                bench.count("audit") shouldBe 0
            }
        }

        test("stops when the database refuses in the middle") {
            val broken = AuthDatabase(Servers.shared())
            broken.migrated { database ->
                val walk = TenantWalk(LoginBench.of(database).tenants)
                walk.each {
                    broken.revoke("tenants")
                    true
                } shouldBe false
            }
        }

        test("says so when the database refuses") {
            val broken = AuthDatabase(Servers.shared())
            broken.migrated { database ->
                val bench = LoginBench.of(database)
                listOf(THROTTLES, "tenants").forEach { table ->
                    broken.execute("revoke all on kortex_auth.$table from ${broken.user}")
                    Cleaning(database = bench.tenants, clock = bench.clock, auditTime = 90.days).clean() shouldBe false
                }
            }
        }
    }
})
