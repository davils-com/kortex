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

import com.davils.kortex.addon.authservice.AuthMailModel
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.addon.authservice.MailEncryption
import com.davils.kortex.addon.authservice.MailLinks
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.AuthService
import com.davils.kortex.addon.authservice.fixture.MailServer
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kron.core.JobId
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val HOST: String = "localhost"
private const val ANCHOR: String = "mail/ca.crt"
private const val PHRASE: String = "mail/phrase"
private const val FIRST: String = "synthetic phrase one"
private const val SECOND: String = "synthetic phrase two"
private const val PAGE: String = "https://example.org/#{token}"
private const val ADA: String = "ada@example.org"
private const val MIRIAM: String = "miriam@example.org"
private const val THIRD: Int = 3
private const val FOURTH: Int = 4
private const val ACCEPTED: Int = 202
private val patience: Duration = 20.seconds

private fun modelOf(port: Int, encryption: MailEncryption, isKnown: Boolean): AuthModel = AuthModel(
    party = AuthService.party,
    knownTenants = mapOf(AuthService.TENANT to "Acme"),
    rotationInterval = 1.seconds,
    mail = AuthMailModel(
        host = HOST,
        port = port,
        encryption = encryption,
        tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
        user = "login".takeIf { isKnown },
        passwordFile = PHRASE.takeIf { isKnown },
        sender = "login@example.org",
        links = MailLinks(verify = PAGE, reset = PAGE, invite = PAGE),
    ),
)

private suspend fun AuthService.register(address: String) {
    val fields = mapOf("email" to address, "password" to "a phrase for the tests")
    val answer = browser().post("registrations", JsonObject(fields.mapValues { (_, value) -> JsonPrimitive(value) }))
    answer.status shouldBe ACCEPTED
}

private suspend fun AuthService.delivered() {
    val handle = checkNotNull(jobs[JobId("auth-messages")])
    val before = handle.lastRun.value
    val _ = handle.runNow()
    eventually(patience) { handle.lastRun.value shouldNotBe before }
}

class MailerTest : FunSpec({
    context("the mails of the addon") {
        test("go over TLS to a server that knows the password, also after both were exchanged") {
            val pki = TestPki.create()
            MailServer(pki.context(TlsRole.Server, pki.server(HOST))).use { server ->
                val database = AuthDatabase(Servers.shared())
                database.materials.anchor(ANCHOR, pki.anchor)
                database.materials.secret(name = PHRASE, text = FIRST)
                val model = modelOf(port = server.port, encryption = MailEncryption.Implicit, isKnown = true)
                AuthService.serve(model = model, database = database, configure = { }) { service ->
                    service.register(ADA)
                    eventually(patience) { server.mails.size shouldBe 1 }
                    server.mails.first() shouldContain "https://example.org/#"
                    database.materials.secret(name = PHRASE, text = SECOND)
                    service.register(MIRIAM)
                    eventually(patience) { server.mails.size shouldBe 2 }
                    server.phrases.toSet() shouldContainExactly setOf(FIRST, SECOND)
                    service.register("eva@example.org")
                    eventually(patience) { server.mails.size shouldBe THIRD }
                    database.materials.remove(PHRASE)
                    service.register("jonas@example.org")
                    eventually(patience) { server.mails.size shouldBe FOURTH }
                    server.phrases.toSet() shouldContainExactly setOf(FIRST, SECOND)
                }
            }
        }

        test("reach a server whose authority became known while the service ran") {
            val pki = TestPki.create()
            MailServer(pki.context(TlsRole.Server, pki.server(HOST))).use { server ->
                val database = AuthDatabase(Servers.shared())
                database.materials.anchor(ANCHOR, TestPki.create().anchor)
                val model = modelOf(port = server.port, encryption = MailEncryption.Implicit, isKnown = false)
                AuthService.serve(model = model, database = database, configure = { }) { service ->
                    service.register(ADA)
                    service.delivered()
                    server.mails.size shouldBe 0
                    database.materials.anchor(ANCHOR, pki.anchor)
                    eventually(patience) {
                        database.execute("update kortex_auth.messages set due_at = now()")
                        service.delivered()
                        server.mails.size shouldBe 1
                    }
                }
            }
        }

        test("never go in the clear when the server offers no TLS") {
            MailServer(tls = null).use { server ->
                val database = AuthDatabase(Servers.shared())
                database.materials.anchor(ANCHOR, TestPki.create().anchor)
                val model = modelOf(port = server.port, encryption = MailEncryption.StartTls, isKnown = false)
                AuthService.serve(model = model, database = database, configure = { }) { service ->
                    service.register(ADA)
                    service.delivered()
                    server.mails.size shouldBe 0
                }
            }
        }

        test("go to a server beside the service without a password") {
            MailServer(tls = null).use { server ->
                val model = modelOf(port = server.port, encryption = MailEncryption.Off, isKnown = false)
                val database = AuthDatabase(Servers.shared())
                AuthService.serve(model = model, database = database, configure = { }) { service ->
                    service.register(ADA)
                    eventually(patience) { server.mails.size shouldBe 1 }
                    service.register(MIRIAM)
                    eventually(patience) { server.mails.size shouldBe 2 }
                    server.phrases.size shouldBe 0
                }
            }
        }
    }
})
