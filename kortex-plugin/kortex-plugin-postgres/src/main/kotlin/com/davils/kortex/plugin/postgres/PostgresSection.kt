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

package com.davils.kortex.plugin.postgres

import com.davils.knot.configuration.core.configuration
import com.davils.knot.configuration.core.validated
import com.davils.konnect.core.port.Port
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.krypt.tls.TlsRole

private const val SECTION: String = "postgres"
private const val TLS: String = "/tls"

/**
 * The section `postgres` of the configuration of a service, which configures [Postgres] from a [PostgresModel].
 *
 * ```kotlin
 * val database = PostgresSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Postgres, database)
 * }
 * ```
 *
 * The preparation builds the TLS context of a client from the key material of the section, without the trust store
 * of the JDK, unless the section is plaintext, and turns the password into a `SecretText`; every missing or broken
 * piece of material is reported at once. What the caller of `install` sets afterwards overrides the section.
 *
 * @since 1.0.0
 */
public val PostgresSection: Section<PostgresModel, PostgresBuilder> =
    section(configuration<PostgresModel>(SECTION) { validated() }, isPlaintext = PostgresModel::isPlaintext) { model ->
        val material = model.tls.takeUnless { model.isPlaintext }
        val context = material?.let { found -> context(role = TlsRole.Client, material = found, at = TLS) }
        val password = model.password?.let(::secretText)
        val servers = model.endpoint
        val pool = model.pool
        val timeouts = model.timeouts
        configure {
            isConnectedOnStart = model.isConnectedOnStart
            drainTimeout = model.drainTimeout
            database {
                applicationName = model.applicationName
                isPlaintextPasswordAllowed = model.isPlaintext
                endpoint {
                    host = servers.host
                    port = Port(servers.port)
                    database = servers.database
                    servers.failover.forEach { standby -> failover(standby, Port(servers.port)) }
                }
                credentials(model.user, password)
                tls {
                    isDisabled = model.isPlaintext
                    this.context = context
                }
                pool {
                    maxSize = pool.maxSize
                    minIdle = pool.minIdle
                    borrowTimeout = pool.borrowTimeout
                    maxLifetime = pool.maxLifetime
                    idleTimeout = pool.idleTimeout
                }
                connection {
                    connectTimeout = timeouts.connect
                    loginTimeout = timeouts.login
                    socketTimeout = timeouts.socket
                }
            }
        }
    }
