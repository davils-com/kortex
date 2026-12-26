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

import com.davils.kaddon.core.HostBuilder
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.Auth
import com.davils.kortex.addon.authservice.AuthBuilder
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.addon.authservice.AuthPartyModel
import com.davils.kortex.addon.authservice.AuthSection
import com.davils.kortex.addon.authservice.AuthSession
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.job.JobBoard
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.ServerBuilder
import com.davils.kortex.testing.withTestService
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.defaultRequest
import java.net.http.HttpClient as JdkHttpClient

private const val LOOPBACK: String = "127.0.0.1"
private const val HTTP_1_1: String = "http/1.1"

internal class AuthService private constructor(
    private val client: HttpClient,
    val session: AuthSession,
    val jobs: JobBoard,
    val meshPort: Int,
) {
    fun browser(slug: String = TENANT): Browser = Browser(client = client, slug = slug, origin = SoftKey.ORIGIN)

    fun app(oauth: OAuthClient): App = App(http = client, slug = TENANT, client = oauth)

    companion object {
        const val NAME: String = "auth"
        const val TENANT: String = "acme"
        const val KEYS: String = "auth/keys"
        const val INDEX: String = "auth/index"
        const val OWNER: String = "auth/owner"
        const val OWNER_CODE: String = "b3duZXIgb2YgdGhlIHRlc3RzLCBvbmNlIGFuZCBmaXJ"

        val party: AuthPartyModel =
            AuthPartyModel(id = SoftKey.PARTY, name = "Example", allowedOrigins = listOf(SoftKey.ORIGIN))

        suspend fun serve(
            model: AuthModel = AuthModel(party = party, knownTenants = mapOf(TENANT to "Acme")),
            database: AuthDatabase,
            others: HostBuilder.() -> Unit = {},
            pki: TestPki? = null,
            configure: AuthBuilder.() -> Unit,
            block: suspend (AuthService) -> Unit,
        ) {
            val known = pki ?: TestPki.create()
            val installing = installing(model = model, database = database, pki = known, configure = configure)
            withTestService(configure = {
                kaddon {
                    others()
                    installing()
                }
            }) { service ->
                val listeners = checkNotNull(service.addon(Server))
                val session = checkNotNull(service.addon(Auth))
                clientOf(known, checkNotNull(listeners.httpPort)).use { client ->
                    val served = AuthService(
                        client = client,
                        session = session,
                        jobs = checkNotNull(service.addon(Jobs)),
                        meshPort = checkNotNull(listeners.meshPort),
                    )
                    block(served)
                }
            }
        }

        suspend fun installing(
            model: AuthModel,
            database: AuthDatabase,
            pki: TestPki,
            configure: AuthBuilder.() -> Unit,
        ): HostBuilder.() -> Unit {
            val tls = pki.context(TlsRole.Server, pki.server(LOOPBACK)) { applicationProtocols = listOf(HTTP_1_1) }
            val mesh = pki.meshServer(NAME)
            val storing = database.installing()
            database.materials.secret(name = KEYS, text = ringTextOf("k1"))
            database.materials.secret(name = INDEX, text = ringTextOf("i1"))
            database.materials.secret(name = OWNER, text = OWNER_CODE)
            val prepared = when (val outcome = AuthSection.prepare(model, database.materials.materials())) {
                is Outcome.Success -> outcome.value
                is Outcome.Failure -> error("The section was refused: ${outcome.failure}")
            }
            return {
                storing()
                install(Jobs) { }
                install(Server) { listening(context = tls, meshed = mesh) }
                install(Auth) {
                    prepared.applyTo(this)
                    configure()
                }
            }
        }

        private fun ServerBuilder.listening(context: TlsContext, meshed: TlsContext) {
            mesh {
                host = LOOPBACK
                port = Port(0)
                tls = meshed
            }
            http {
                host = LOOPBACK
                port = Port(0)
                tls = context
            }
        }

        private fun clientOf(pki: TestPki, port: Int): HttpClient {
            val context = pki.context(role = TlsRole.Client) { applicationProtocols = listOf(HTTP_1_1) }
            return HttpClient(Java) {
                followRedirects = false
                defaultRequest { url("https://$LOOPBACK:$port") }
                engine {
                    protocolVersion = JdkHttpClient.Version.HTTP_1_1
                    config {
                        sslContext(context.sslContext)
                        sslParameters(context.parameters(LOOPBACK))
                    }
                }
            }
        }
    }
}
