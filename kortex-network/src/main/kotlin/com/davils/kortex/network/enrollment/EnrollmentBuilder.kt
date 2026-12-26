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

package com.davils.kortex.network.enrollment

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate

/**
 * Describes how a service without a certificate enrolls with the authority of a mesh: where its bootstrap listener
 * is, the join token, and the authorities to trust, which come with the token, so that the service talks to the
 * authority over TLS verified from its first byte.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class EnrollmentBuilder internal constructor() : ValidatingBuilder<EnrollmentConfiguration>() {
    override val subject: String get() = "enrollment"

    /**
     * The hosts of the bootstrap listeners of the authority, one to [MAX_HOSTS], one for each of its instances. They
     * are asked in their order; the next one is asked only when one cannot be reached or cannot issue now. A host that
     * listens on a port of its own names it, such as `10.0.0.7:19444` or `[fd00::7]:19444`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var hosts: List<String> = emptyList()
        set(value) {
            checkOpen()
            field = value.toList()
        }

    /**
     * The port of the bootstrap listener; the default of
     * [BootstrapListenerBuilder][com.davils.kortex.network.server.BootstrapListenerBuilder] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var port: Port = DEFAULT_PORT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the service of the authority; [DEFAULT_SERVICE] by default. The certificate of the bootstrap
     * listener must name `spiffe://<trust domain>/service/<service>`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var service: String = DEFAULT_SERVICE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the trust domain of the mesh, such as `prod.example`.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var trustDomain: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The authorities the mesh trusts, which come with the token.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var anchors: List<Certificate> = emptyList()
        set(value) {
            checkOpen()
            field = value.toList()
        }

    /**
     * The join token; it is revealed only for the one request that consumes it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var token: SecretText? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The type of the key the service gets; P-256 by default. Allowed are the types TLS has a signature scheme for:
     * P-256, P-384, P-521, Ed25519, Ed448 and RSA from 3072 bits on.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var keyType: KeyType = KeyType.P256
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): EnrollmentConfiguration = EnrollmentConfiguration(
        hosts = hosts,
        port = port,
        service = service,
        trustDomain = TrustDomain.parse(trustDomain).getOrNull(),
        anchors = anchors,
        token = token,
        keyType = keyType,
    )

    /**
     * The defaults of the enrollment.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the service of the authority unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SERVICE: String = "authority"

        /**
         * The most hosts of an authority.
         *
         * @since 1.0.0
         */
        public const val MAX_HOSTS: Int = 64

        /**
         * The port of the bootstrap listener unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_PORT: Port = Port(9444)
    }
}
