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

import com.davils.kaddon.core.HostBuilder
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Scheme
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.Post
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.ringTextOf
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val LISTS: String = "lists"
private const val KNOWN: String = "a phrase everybody knows"
private const val LONG: Int = 5_000
private const val LINES: Int = 3_000
private const val INVALID: Int = 400
private val patience: Duration = 15.seconds
private val listed: AuthModel = AuthModel(
    party = AuthService.party,
    knownPasswords = "$LISTS://known.txt",
    knownTenants = mapOf(AuthService.TENANT to "Acme"),
)

private fun HostBuilder.mounted(provider: MemoryProvider) {
    install(FileSystem) { katalog { mount(Scheme.of(LISTS)) { memory(provider) } } }
}

private fun listed(text: String): MemoryProvider {
    val provider = memoryProvider()
    val _ = provider.put("known.txt", text)
    return provider
}

private suspend fun refusal(
    model: AuthModel,
    database: AuthDatabase? = null,
    others: HostBuilder.() -> Unit = {},
): String {
    val storing = database ?: AuthDatabase(Servers.shared())
    val pki = TestPki.create()
    val installing = AuthService.installing(model = model, database = storing, pki = pki) { sender = Post() }
    return refusalOf {
        others()
        installing()
    }
}

class AuthStartTest : FunSpec({
    context("the start of the service") {
        test("is refused with a role that no row security binds") {
            val server = Servers.shared()
            val database = AuthDatabase(server)
            val _ = server.execute("alter role ${database.user} bypassrls")
            refusal(AuthModel(party = AuthService.party), database) shouldContain "bypasses row security"
        }

        test("is refused without the list of known passwords or with a broken one") {
            refusal(model = listed, others = { mounted(memoryProvider()) }) shouldContain "cannot be read"
            val long = "a".repeat(LONG)
            refusal(model = listed, others = { mounted(listed(long)) }) shouldContain "a line of more than"
        }
    }

    context("the code of the first owner") {
        test("has to be there and as long as 32 bytes are") {
            val database = AuthDatabase(Servers.shared())
            val administration = AuthAdministrationModel(ownerCodes = mapOf(AuthService.TENANT to AuthService.OWNER))
            val model = AuthModel(party = AuthService.party, administration = administration)
            listOf(null, "short").forEach { code ->
                code?.let { text -> database.materials.secret(name = AuthService.OWNER, text = text) }
                val prepared = AuthSection.prepare(model, database.materials.materials())
                "${(prepared as Outcome.Failure).failure}" shouldContain "/administration/owners/acme"
            }
        }
    }

    context("the list of known passwords") {
        test("refuses them however they are written") {
            val lines = List(LINES) { index -> "password-$index" } + KNOWN
            val text = lines.joinToString(separator = "\r\n", postfix = "\n\n")
            AuthService.serve(
                model = listed,
                database = AuthDatabase(Servers.shared()),
                others = { mounted(listed(text)) },
                configure = { sender = Post() },
            ) { service ->
                val fields = mapOf("email" to "ada@example.org", "password" to KNOWN.uppercase())
                val body = JsonObject(fields.mapValues { (_, value) -> JsonPrimitive(value) })
                val answer = service.browser().post("registrations", body)
                answer.status shouldBe INVALID
                answer.list("password") shouldBe listOf(JsonPrimitive("known"))
            }
        }
    }

    context("the keys") {
        test("are exchanged while the service runs, and broken ones are refused") {
            val database = AuthDatabase(Servers.shared())
            val witness = ServiceWitness()
            val model = AuthModel(party = AuthService.party, rotationInterval = 1.seconds)
            AuthService.serve(
                model = model,
                database = database,
                others = { witness.installIn(this) },
                configure = { sender = Post() },
            ) { _ ->
                witness.health("auth").status shouldBe HealthStatus.Up
                database.materials.secret(name = AuthService.KEYS, text = "broken")
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Degraded }
                database.materials.secret(name = AuthService.KEYS, text = ringTextOf("k2", "k1"))
                eventually(patience) { witness.health("auth").status shouldBe HealthStatus.Up }
            }
        }
    }
})
