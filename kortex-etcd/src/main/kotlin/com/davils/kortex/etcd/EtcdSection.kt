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

package com.davils.kortex.etcd

import com.davils.knot.configuration.core.configuration
import com.davils.knot.configuration.core.validated
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.krypt.tls.TlsRole
import com.davils.kvant.core.endpoint.Endpoint

private const val SECTION: String = "etcd"
private const val TLS: String = "/tls"
private const val H2: String = "h2"

/**
 * The section `etcd` of the configuration of a service, which configures [Etcd] from an [EtcdModel].
 *
 * ```kotlin
 * val etcd = EtcdSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Etcd, etcd)
 * }
 * ```
 *
 * The preparation builds the TLS context of a client from the key material of the section, with h2 and without the
 * trust store of the JDK, and turns the password into a `SecretText`; every missing or broken piece of material is
 * reported at once. What the caller of `install` sets afterwards overrides the section.
 *
 * @since 1.0.0
 */
public val EtcdSection: Section<EtcdModel, EtcdBuilder> =
    section(configuration<EtcdModel>(SECTION) { validated() }) { model ->
        val context = context(role = TlsRole.Client, material = model.tls, at = TLS) {
            applicationProtocols = listOf(H2)
        }
        val user = model.user
        val password = model.password?.let(::secretText)
        val timeouts = model.timeouts
        configure {
            tls = context
            isConnectedOnStart = model.isConnectedOnStart
            if (user != null && password != null) password(user, password)
            client {
                discovery { static(model.endpoints.mapNotNull(Endpoint::parseOrNull)) }
                timeouts {
                    connect = timeouts.connect
                    call = timeouts.call
                    attempt = timeouts.attempt
                    streamProbe = timeouts.streamProbe
                }
            }
        }
    }
