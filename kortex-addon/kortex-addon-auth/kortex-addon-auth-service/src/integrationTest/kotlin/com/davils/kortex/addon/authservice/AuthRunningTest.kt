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

package com.davils.kortex.addon.authservice

import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.EMAIL
import com.davils.kortex.addon.authservice.fixture.MISSING
import com.davils.kortex.addon.authservice.fixture.OK
import com.davils.kortex.addon.authservice.fixture.PASSWORD
import com.davils.kortex.addon.authservice.fixture.PHRASE_FIELD
import com.davils.kortex.addon.authservice.fixture.Post
import com.davils.kortex.addon.authservice.fixture.REGISTRATIONS
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.ringOf
import com.davils.kortex.addon.authservice.fixture.ringTextOf
import com.davils.kortex.addon.authservice.fixture.sent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.internal.key.SealingKms
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome
import com.davils.krypt.primitive.Crypto
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val JWT_ISSUER: String = "https://login.example.org"
private const val WELL_KNOWN: String = "/auth/${AuthService.TENANT}/.well-known/openid-configuration"
private const val CLEANING: String = "auth-cleaning"
private const val DELIVERY: String = "auth-messages"
private const val ROTATION: String = "auth-keys"
private const val NAME: String = "Acme"
private val patience: Duration = 20.seconds
private val tenants: Map<String, String> = mapOf(AuthService.TENANT to NAME)

private suspend fun AuthService.outcomeOf(job: String): JobOutcome {
    val handle = checkNotNull(jobs[JobId(job)])
    val before = handle.lastRun.value
    val _ = handle.runNow()
    eventually(patience) { handle.lastRun.value shouldNotBe before }
    return checkNotNull(handle.lastRun.value).outcome
}

private suspend fun refusal(model: AuthModel, database: AuthDatabase, others: () -> Unit = {}): String {
    val pki = TestPki.create()
    val installing = AuthService.installing(model = model, database = database, pki = pki) { sender = Post() }
    return refusalOf {
        others()
        installing()
    }
}

private suspend fun closed(table: String): AuthDatabase {
    val database = AuthDatabase(Servers.shared())
    database.migrated { }
    database.execute("alter table kortex_auth.$table add constraint closed check (false) not valid")
    return database
}

class AuthRunningTest : FunSpec({
    context("the start of the service") {
        test("is refused when the database does not take what the configuration names") {
            val party = AuthService.party
            val known = mapOf(AuthService.TENANT to listOf(shop()))
            mapOf(
                "tenants" to AuthModel(party = party, knownTenants = tenants),
                "clients" to AuthModel(party = party, knownTenants = tenants, knownClients = known),
            ).forEach { (table, model) ->
                val database = closed(table)
                refusal(model, database) shouldContain "The ${table.removeSuffix("s")}"
            }
        }

        test("is refused when the permissions of the service cannot be stored") {
            val told = refusal(AuthModel(party = AuthService.party), closed("permissions"))
            told shouldContain "The permissions of the auth service cannot be stored"
        }

        test("is refused with keys that broke after the configuration was read") {
            val database = AuthDatabase(Servers.shared())
            val told = refusal(AuthModel(party = AuthService.party), database) {
                database.materials.secret(name = AuthService.KEYS, text = "broken")
            }
            told shouldContain "The keys ${AuthService.KEYS} cannot be used"
        }
    }

    context("the addresses and the keys of the configuration") {
        test("are the ones the applications see") {
            val model = AuthModel(
                party = AuthService.party,
                knownTenants = tenants,
                knownClients = mapOf(AuthService.TENANT to listOf(shop())),
                tokens = AuthTokenModel(address = JWT_ISSUER, loginPage = "$JWT_ISSUER/start#authorization={token}"),
                administration = AuthAdministrationModel(allowedExposures = emptySet()),
            )
            val foreign = SealingKms(Sealing(Crypto()) { ringOf("k9") })
            AuthService.serve(model = model, database = AuthDatabase(Servers.shared()), configure = {
                sender = Post()
                keyManagement = foreign
            }) { service ->
                val app = service.app(shop())
                app.get(WELL_KNOWN).text("issuer") shouldBe "$JWT_ISSUER/auth/${AuthService.TENANT}"
                app.get("/auth/${AuthService.TENANT}/keys").list("keys").size shouldBe 1
                app.authorize().location shouldStartWith "$JWT_ISSUER/start#"
                service.browser().get("admin/users").status shouldBe MISSING
            }
        }
    }

    context("the jobs of the addon") {
        test("fail when the database does not answer") {
            val database = AuthDatabase(Servers.shared())
            AuthService.serve(database = database, configure = { sender = Post() }) { service ->
                val jobs = listOf(CLEANING, DELIVERY, ROTATION)
                jobs.map { job -> service.outcomeOf(job) }.toSet() shouldBe setOf(JobOutcome.Succeeded)
                listOf("messages", "tenants").forEach(database::revoke)
                jobs.map { job -> service.outcomeOf(job) }.toSet() shouldBe setOf(JobOutcome.Failed)
            }
        }

        test("change the signing keys of a tenant in time") {
            val database = AuthDatabase(Servers.shared())
            val model = AuthModel(party = AuthService.party, knownTenants = tenants)
            AuthService.serve(model = model, database = database, configure = { sender = Post() }) { service ->
                val app = service.app(shop())
                app.get("/auth/${AuthService.TENANT}/keys").status shouldBe OK
                service.outcomeOf(ROTATION) shouldBe JobOutcome.Succeeded
            }
        }
    }

    context("the health of the addon") {
        test("tells when the mails do not leave and when keys are broken") {
            val database = AuthDatabase(Servers.shared())
            val witness = ServiceWitness()
            val post = Post { MessageOutcome.Later }
            val model = AuthModel(party = AuthService.party, knownTenants = tenants, rotationInterval = 1.seconds)
            AuthService.serve(
                model = model,
                database = database,
                others = { witness.installIn(this) },
                configure = { sender = post },
            ) { service ->
                val names = listOf("a", "b", "c").map { name -> "$name@example.org" }
                names.forEach { name ->
                    service.browser().post(REGISTRATIONS, sent(EMAIL to name, PHRASE_FIELD to PASSWORD))
                }
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Degraded }
                post.outcome = { MessageOutcome.Delivered }
                database.execute("update kortex_auth.messages set due_at = now()")
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Up }
                database.materials.secret(name = AuthService.KEYS, text = "broken")
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Degraded }
                database.materials.secret(name = AuthService.KEYS, text = ringTextOf("k1"))
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Up }
            }
        }
    }
})
