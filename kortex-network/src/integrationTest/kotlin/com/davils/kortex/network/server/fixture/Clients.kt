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

package com.davils.kortex.network.server.fixture

import com.davils.konnect.ipc.client.http.IpcHttp
import com.davils.konnect.ipc.client.ipcClient
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import java.net.http.HttpClient as JdkHttpClient

internal const val LOOPBACK: String = "127.0.0.1"
internal const val H2: String = "h2"
internal const val HTTP_1_1: String = "http/1.1"

internal suspend fun publicContext(pki: TestPki): TlsContext = pki.context(
    role = TlsRole.Server,
    identity = pki.server(LOOPBACK),
) { applicationProtocols = listOf(H2, HTTP_1_1) }

internal fun trustingClient(pki: TestPki, identity: Identity? = null): HttpClient {
    val context = pki.context(role = TlsRole.Client, identity = identity) {
        applicationProtocols = listOf(H2, HTTP_1_1)
    }
    return HttpClient(Java) {
        engine {
            protocolVersion = JdkHttpClient.Version.HTTP_2
            config {
                sslContext(context.sslContext)
                sslParameters(context.parameters(LOOPBACK))
            }
        }
    }
}

internal fun meshClientOf(context: TlsContext): HttpClient = HttpClient(Java) {
    engine {
        protocolVersion = JdkHttpClient.Version.HTTP_2
        config {
            sslContext(context.sslContext)
            sslParameters(context.parameters())
        }
    }
}

internal fun plainClient(): HttpClient = HttpClient(Java) {
    engine { protocolVersion = JdkHttpClient.Version.HTTP_1_1 }
}

private const val SUFFIX_LENGTH: Int = 8

internal fun ipcAddress(): IpcAddress {
    val random = UUID.randomUUID().toString()
    return IpcAddress.Named(IpcName("kortex-test-" + random.take(SUFFIX_LENGTH)))
}

internal fun ipcClientOf(address: IpcAddress, dispatcher: CoroutineDispatcher = Dispatchers.IO): HttpClient =
    HttpClient(IpcHttp) {
        engine { connector = ipcClient(dispatcher) { this.address = address } }
    }
