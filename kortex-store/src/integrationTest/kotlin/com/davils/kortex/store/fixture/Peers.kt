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

package com.davils.kortex.store.fixture

import com.davils.konnect.ipc.client.http.IpcHttp
import com.davils.konnect.ipc.client.ipcClient
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.krypt.tls.TlsContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import java.net.http.HttpClient as JdkHttpClient

internal const val LOOPBACK: String = "127.0.0.1"

private const val SUFFIX_LENGTH: Int = 8

private val process: ProcessHandle.Info = ProcessHandle.current().info()

internal val ipcPrincipal: String = "ipc:" + process.user().orElseThrow()

internal fun ipcAddress(): IpcAddress {
    val random = UUID.randomUUID().toString()
    return IpcAddress.Named(IpcName("kortex-store-" + random.take(SUFFIX_LENGTH)))
}

internal fun ipcClientOf(address: IpcAddress, dispatcher: CoroutineDispatcher = Dispatchers.IO): HttpClient =
    HttpClient(IpcHttp) {
        expectSuccess = false
        engine { connector = ipcClient(dispatcher) { this.address = address } }
    }

internal fun meshClientOf(context: TlsContext): HttpClient = HttpClient(Java) {
    expectSuccess = false
    engine {
        protocolVersion = JdkHttpClient.Version.HTTP_2
        config {
            sslContext(context.sslContext)
            sslParameters(context.parameters())
        }
    }
}
