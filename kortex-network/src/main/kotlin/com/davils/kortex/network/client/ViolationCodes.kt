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

package com.davils.kortex.network.client

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Clients] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of a target is not the name of a service.
     *
     * @since 1.0.0
     */
    public val INVALID_SERVICE: ViolationCode = ViolationCode("kortex.client.invalid-service")

    /**
     * A target names no endpoint and the clients have no discovery.
     *
     * @since 1.0.0
     */
    public val NO_ENDPOINT: ViolationCode = ViolationCode("kortex.client.no-endpoint")

    /**
     * A target may reach the mesh, but no TLS context is given for it.
     *
     * @since 1.0.0
     */
    public val TLS_REQUIRED: ViolationCode = ViolationCode("kortex.client.tls-required")

    /**
     * A TLS context is not of the client role, trusts the trust store of the JDK, or authorizes no server.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kortex.client.tls-mismatch")

    /**
     * A duration or a number is out of its range.
     *
     * @since 1.0.0
     */
    public val OUT_OF_RANGE: ViolationCode = ViolationCode("kortex.client.out-of-range")

    /**
     * A target of the section `clients` names a blank host.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS: ViolationCode = ViolationCode("kortex.client.invalid-address")

    /**
     * A target of the section `clients` has a port outside 1 to 65535.
     *
     * @since 1.0.0
     */
    public val INVALID_PORT: ViolationCode = ViolationCode("kortex.client.invalid-port")

    /**
     * A target of the section `clients` has no IPC name Konnect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_IPC_NAME: ViolationCode = ViolationCode("kortex.client.invalid-ipc-name")

    /**
     * The section `clients` has key material but no trust domain.
     *
     * @since 1.0.0
     */
    public val MISSING_TRUST_DOMAIN: ViolationCode = ViolationCode("kortex.client.missing-trust-domain")

    /**
     * A trust domain of the section `clients` is no trust domain.
     *
     * @since 1.0.0
     */
    public val INVALID_TRUST_DOMAIN: ViolationCode = ViolationCode("kortex.client.invalid-trust-domain")

    /**
     * The section `clients` names trust domains but no key material, so that they would have no effect.
     *
     * @since 1.0.0
     */
    public val WITHOUT_EFFECT: ViolationCode = ViolationCode("kortex.client.without-effect")
}
