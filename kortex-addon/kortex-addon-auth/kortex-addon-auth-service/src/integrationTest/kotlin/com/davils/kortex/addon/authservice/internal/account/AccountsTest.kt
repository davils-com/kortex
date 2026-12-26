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

package com.davils.kortex.addon.authservice.internal.account

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.internal.password.StoredPassword
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.NewTenant
import com.davils.kortex.addon.authservice.internal.tenant.Tenants
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val RIVALS: Int = 8
private const val COUNT: String = "select count(*) as found from kortex_auth.accounts"

private val at = Instant.fromEpochSeconds(1_800_000_000)
private val name = Identifier.of(IdentifierKind.Username, "miriam").shouldNotBeNull()
private val mail = Identifier.of(IdentifierKind.Email, "miriam@example.org").shouldNotBeNull()

private fun newAccount(vararg identifiers: Identifier, password: StoredPassword? = null): NewAccount = NewAccount(
    id = Uuid.random(),
    state = AccountState.Unverified,
    identifiers = identifiers.asList(),
    password = password,
)

private fun Outcome<*, DatabaseFailure>.condition(): Condition? =
    (failureOrNull() as? DatabaseFailure.Server)?.condition

private suspend fun Database.tenant(slug: String): Uuid {
    val tenant = NewTenant(id = Uuid.random(), slug = slug, name = slug)
    val added = transaction { Tenants(this).add(tenant, at) }
    added.getOrNull().shouldNotBeNull()
    return tenant.id
}

private suspend fun TenantDatabase.add(tenant: Uuid, account: NewAccount): Outcome<Unit, DatabaseFailure> =
    write(tenant) { Accounts(this, tenant).add(account, at) }

private suspend fun TenantDatabase.find(tenant: Uuid, identifier: Identifier): FoundAccount? =
    read(tenant) { Accounts(this, tenant).find(identifier) }.getOrNull()

private suspend fun TenantDatabase.verify(tenant: Uuid, account: Uuid): Outcome<Boolean, DatabaseFailure> =
    write(tenant) { Accounts(this, tenant).verify(account = account, identifier = mail, at = at) }

class AccountsTest : FunSpec({
    context("the accounts of a tenant") {
        test("are found by user name at once, by mail address once it is verified, and change their state once") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val tenants = TenantDatabase(database)
                val tenant = database.tenant("acme")
                database.read { Tenants(this).find("acme") }.getOrNull()?.id shouldBe tenant
                val account = newAccount(name, mail, password = StoredPassword(hash = "h1", pepper = "p1"))
                tenants.add(tenant, account)
                val found = tenants.find(tenant, name).shouldNotBeNull()
                found.id shouldBe account.id
                found.state shouldBe AccountState.Unverified
                found.password.shouldNotBeNull().hash shouldBe "h1"
                tenants.find(tenant, mail) shouldBe null
                tenants.verify(tenant, account.id).getOrNull() shouldBe true
                tenants.verify(tenant, account.id).getOrNull() shouldBe false
                tenants.find(tenant, mail).shouldNotBeNull().id shouldBe account.id
                val changed = List(2) {
                    val outcome = tenants.write(tenant) {
                        val accounts = Accounts(this, tenant)
                        accounts.changePassword(account.id, StoredPassword(hash = "h2", pepper = "p2"), at)
                        accounts.changeState(
                            account = account.id,
                            from = setOf(AccountState.Unverified),
                            to = AccountState.Active,
                            at = at,
                        )
                    }
                    outcome.getOrNull()
                }
                changed shouldBe listOf(true, false)
                val active = tenants.find(tenant, name).shouldNotBeNull()
                active.state shouldBe AccountState.Active
                active.password.shouldNotBeNull().pepper shouldBe "p2"
            }
        }

        test("have no name when they have nothing to be called by") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                val account = bench.account()
                bench.execute("delete from kortex_auth.identifiers")
                bench.within { Accounts(this, bench.tenantId).name(account) } shouldBe ""
            }
        }

        test("own a user name once, however many register it at the same time") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val tenants = TenantDatabase(database)
                val tenant = database.tenant("acme")
                val outcomes = coroutineScope {
                    val rivals = List(RIVALS) { async { tenants.add(tenant, newAccount(name)) } }
                    rivals.awaitAll()
                }
                outcomes.count { outcome -> outcome is Outcome.Success } shouldBe 1
                outcomes.mapNotNull { outcome -> outcome.condition() }.toSet() shouldBe setOf(Condition.UniqueViolation)
            }
        }

        test("own a mail address only once it is verified, so nobody reserves the address of another") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val tenants = TenantDatabase(database)
                val tenant = database.tenant("acme")
                val squatter = newAccount(mail)
                val owner = newAccount(mail)
                listOf(squatter, owner).forEach { account -> tenants.add(tenant, account).condition() shouldBe null }
                tenants.verify(tenant, owner.id).getOrNull() shouldBe true
                tenants.verify(tenant, squatter.id).condition() shouldBe Condition.UniqueViolation
            }
        }
    }

    context("two tenants in one database") {
        test("never see or write the accounts of each other, even with a statement that asks for them") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val tenants = TenantDatabase(database)
                val first = database.tenant("first")
                val second = database.tenant("second")
                tenants.add(first, newAccount(name))
                tenants.find(second, name) shouldBe null
                tenants.add(second, newAccount(name)).condition() shouldBe null
                val counting = statement(COUNT)
                val seen = tenants.read(second) { single(counting) { row -> row["found", SqlType.Int8] }.bind() }
                seen.getOrNull() shouldBe 1L
                val outside = database.read { single(counting) { row -> row["found", SqlType.Int8] }.bind() }
                outside.getOrNull() shouldBe 0L
                val foreign = tenants.write(second) { Accounts(this, first).add(newAccount(mail), at) }
                foreign.condition() shouldBe Condition.InsufficientPrivilege
                val stolen = statement("update kortex_auth.accounts set state = 'disabled' where tenant = :tenant") {
                    uuid(name = "tenant", value = first)
                }
                tenants.write(second) { execute(stolen).bind() }.getOrNull() shouldBe 0L
            }
        }
    }

    context("the audit") {
        test("can be added to and never changed by the service") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val tenants = TenantDatabase(database)
                val tenant = database.tenant("acme")
                val added = statement(
                    "insert into kortex_auth.audit (tenant, id, at, action, outcome) " +
                        "values (:tenant, gen_random_uuid(), now(), 'login', 'granted')",
                ) { uuid(name = "tenant", value = tenant) }
                tenants.write(tenant) { execute(added).bind() }.getOrNull() shouldBe 1L
                listOf("update kortex_auth.audit set outcome = 'denied'", "delete from kortex_auth.audit")
                    .forEach { refused ->
                        val outcome = tenants.write(tenant) { execute(statement(refused)).bind() }
                        outcome.condition() shouldBe Condition.InsufficientPrivilege
                    }
            }
        }
    }
})
