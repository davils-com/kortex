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

package com.davils.kortex.controlplane.etcd

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext
import com.davils.kvant.core.config.ClientConfigurationBuilder
import com.davils.kvant.core.security.Authentication

/**
 * Describes how a service reaches etcd: the TLS context, the authentication and the client of kvant.
 *
 * ```
 * install(Etcd) {
 *     tls = etcdContext
 *     client {
 *         endpoints("https://etcd-0.internal:2379", "https://etcd-1.internal:2379", "https://etcd-2.internal:2379")
 *         timeouts {
 *             call = 5.seconds
 *             attempt = 1.seconds
 *         }
 *     }
 * }
 * ```
 *
 * etcd is reached only over TLS 1.3 with the context set here; the client authenticates by the certificate of the
 * context unless [password] is called. [client] describes the endpoints, the limits, the timeouts, the resilience and
 * the version policy with the DSL of kvant; the addon sets the TLS context, the authentication and the telemetry
 * itself, so a description that switches plaintext on fails the start. A member that hangs costs a read no more than
 * the `attempt` timeout of kvant before it is asked on another member, while a write that reached it fails as unknown
 * after the `call` timeout. kvant lets a call take 15 seconds unless `call` is set, longer than a caller on the mesh
 * waits for its answer, 10 seconds by default: set it below that. Not thread-safe: a builder is filled by one
 * caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class EtcdBuilder internal constructor() : ValidatingBuilder<EtcdConfiguration>() {
    private var client: (ClientConfigurationBuilder.() -> Unit)? = null
    private var isDescribedTwice: Boolean = false
    private var authentication: Authentication = Authentication.Certificate

    override val subject: String get() = "etcd"

    /**
     * The TLS context of the client role through which etcd is reached; required. It must not trust the trust store
     * of the JDK, must verify the host name of the members or authorize them, must offer h2 and, unless [password]
     * is called, must carry the identity whose certificate authenticates the service.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tls: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The key the start reads to prove that etcd lets the service in, `/kortex/` by default: a user that etcd does
     * not know or that may not read the key fails the start instead of the first call of the service.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var probe: String = DEFAULT_PROBE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the start of the service reaches etcd once, reads [probe] and fails when it cannot; true by default,
     * so that a service never runs without the state of its mesh.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isConnectedOnStart: Boolean = true
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator of etcd: a lower-case letter, then lower-case letters, digits and `_`; `etcd`
     * by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_INDICATOR
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far etcd pulls the readiness of the service down; [Impact.Critical] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Opens the client of etcd; [EtcdConnector.Network] unless the test harness of Kortex hands in the etcd in
     * memory.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    @DavilsInternal
    public var connector: EtcdConnector = EtcdConnector.Network
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Authenticates the service by the certificate of [tls], whose common name etcd takes as the user; the default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun certificate() {
        checkOpen()
        authentication = Authentication.Certificate
    }

    /**
     * Authenticates the service as [user] with [password]; the password is sent only over [tls] with verified host
     * names and is never kept as a `String`.
     *
     * @param user the user of etcd.
     * @param password the password of the user.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun password(user: String, password: SecretText) {
        checkOpen()
        authentication = Authentication.Password(user, password)
    }

    /**
     * Describes the client with the DSL of kvant; required, once. It is evaluated when the addon starts, so a
     * problem of the description fails the start of the service with the report of kvant.
     *
     * @param configure the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun client(configure: ClientConfigurationBuilder.() -> Unit) {
        checkOpen()
        isDescribedTwice = isDescribedTwice || client != null
        client = configure
    }

    @OptIn(DavilsInternal::class)
    override fun assemble(): EtcdConfiguration = EtcdConfiguration(
        client = client,
        isDescribedTwice = isDescribedTwice,
        tlsContext = tls,
        authentication = authentication,
        isConnectedOnStart = isConnectedOnStart,
        probe = probe,
        indicator = indicator,
        impact = impact,
        connector = connector,
    )

    /**
     * The defaults of the addon.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the health indicator unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INDICATOR: String = "etcd"

        /**
         * The key the start reads unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PROBE: String = "/kortex/"
    }
}
