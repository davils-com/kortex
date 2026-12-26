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

package com.davils.kortex.network.enrollment.internal

import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.apiClient
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.core.destination.destinationPolicy
import com.davils.kortex.network.enrollment.EnrollmentConfiguration
import com.davils.kortex.network.internal.HostAddress
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.path.TrustAnchor
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import java.net.http.HttpClient as JdkHttpClient

private const val SERVICE_SEGMENT: String = "service"
private val connectTimeout: Duration = 3.seconds
private val callTimeout: Duration = 10.seconds
private val protocols: List<String> = listOf("h2", "http/1.1")

internal class BootstrapClient(private val http: HttpClient, val apis: List<ApiClient>) : AutoCloseable {
    override fun close() {
        http.close()
    }
}

internal fun bootstrapClient(crypto: Crypto, settings: EnrollmentConfiguration): BootstrapClient {
    val trustDomain = settings.trustDomainOrThrow()
    val bundles = BundleSet(listOf(TrustBundle(trustDomain = trustDomain, x509Authorities = settings.anchors)))
    val configuration = tls(TlsRole.Client, crypto) {
        trust {
            anchors = settings.anchors.map(TrustAnchor::of)
            revocation = RevocationMode.Off
        }
        isHostnameVerified = false
        authorizer = SpiffeAuthorizer.ids(bundles, trustDomain.idOf(SERVICE_SEGMENT, settings.service))
        applicationProtocols = protocols
    }
    val context = TlsContext(configuration)
    val http = HttpClient(Java) {
        followRedirects = false
        expectSuccess = false
        engine {
            protocolVersion = JdkHttpClient.Version.HTTP_2
            config {
                proxy(JdkHttpClient.Builder.NO_PROXY)
                connectTimeout(connectTimeout.toJavaDuration())
                sslContext(context.sslContext)
                sslParameters(context.parameters())
            }
        }
    }
    val apis = settings.hosts.mapNotNull(HostAddress::parseOrNull).map { address ->
        apiClient(http) {
            baseUrl = "https://${address.authority}:${address.port(settings.port).value}"
            destinations = destinationPolicy { hosts = setOf(address.host.lowercase()) }
            timeout = Timeout(request = callTimeout)
            isDefaultResilience = false
            isDefaultProtection = false
        }
    }
    return BootstrapClient(http = http, apis = apis)
}
