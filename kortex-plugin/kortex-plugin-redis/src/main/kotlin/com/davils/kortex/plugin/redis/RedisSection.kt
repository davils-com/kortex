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

package com.davils.kortex.plugin.redis

import com.davils.knot.configuration.core.configuration
import com.davils.knot.configuration.core.validated
import com.davils.konnect.core.port.Port
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.krypt.tls.TlsRole

private const val SECTION: String = "redis"
private const val TLS: String = "/tls"

/**
 * The section `redis` of the configuration of a service, which configures [Redis] from a [RedisModel].
 *
 * ```kotlin
 * val cache = RedisSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Redis, cache)
 * }
 * ```
 *
 * The preparation builds the TLS context of a client from the key material of the section, without the trust store
 * of the JDK, unless the section is plaintext, leaves the name of the server to kredis, and turns the password into a
 * `SecretText`; every missing or broken piece of material is reported at once. What the caller of `install` sets
 * afterwards overrides the section.
 *
 * @since 1.0.0
 */
public val RedisSection: Section<RedisModel, RedisBuilder> =
    section(configuration<RedisModel>(SECTION) { validated() }, isPlaintext = RedisModel::isPlaintext) { model ->
        val material = model.tls.takeUnless { model.isPlaintext }
        val context = material?.let { found ->
            context(role = TlsRole.Client, material = found, at = TLS) { serverName = null }
        }
        val password = model.password?.let(::secretText)
        val server = model.endpoint
        val pool = model.pool
        val timeouts = model.timeouts
        configure {
            isConnectedOnStart = model.isConnectedOnStart
            drainTimeout = model.drainTimeout
            client {
                isPlaintextCredentialsAllowed = model.isPlaintext
                password?.let { secret -> credentials(model.user, secret) }
                endpoint {
                    host = server.host
                    port = Port(server.port)
                    database = server.database
                }
                tls {
                    isDisabled = model.isPlaintext
                    this.context = context
                    serverName = model.tls.serverName
                }
                pool {
                    maxSize = pool.maxSize
                    minIdle = pool.minIdle
                    borrowTimeout = pool.borrowTimeout
                    maxAge = pool.maxAge
                    maxIdle = pool.maxIdle
                }
                connection {
                    connectTimeout = timeouts.connect
                    commandTimeout = timeouts.command
                }
            }
        }
    }
