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

package com.davils.kortex.network.client.fixture

import com.davils.konnect.core.port.Port
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI

internal class FixedProxy(port: Port) : ProxySelector() {
    private val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, port.value))

    override fun select(uri: URI): List<Proxy> = listOf(proxy)

    override fun connectFailed(uri: URI, address: SocketAddress, failure: IOException) {
        check(address == proxy.address()) { "Only the proxy is reached" }
    }
}
