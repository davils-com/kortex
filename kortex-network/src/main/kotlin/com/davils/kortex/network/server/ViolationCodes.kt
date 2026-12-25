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

package com.davils.kortex.network.server

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of the listeners and the standard addons reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A server declares no listener.
     *
     * @since 1.0.0
     */
    public val NO_LISTENER: ViolationCode = ViolationCode("kortex.server.no-listener")

    /**
     * A host is blank or a port is 0.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS: ViolationCode = ViolationCode("kortex.server.invalid-address")

    /**
     * A duration is not positive or out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.server.invalid-duration")

    /**
     * The number of TLS handshakes at once is out of its bounds.
     *
     * @since 1.0.0
     */
    public val INVALID_HANDSHAKES: ViolationCode = ViolationCode("kortex.server.invalid-handshakes")

    /**
     * TLS is on, but no context was given.
     *
     * @since 1.0.0
     */
    public val TLS_REQUIRED: ViolationCode = ViolationCode("kortex.server.tls-required")

    /**
     * The TLS settings contradict each other or what a listener needs, such as a context of the client role, a context
     * that trusts the system, or a context while TLS is off.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kortex.server.tls-mismatch")

    /**
     * TLS is switched off, so every connection of a listener travels in plain text.
     *
     * @since 1.0.0
     */
    public val TLS_DISABLED: ViolationCode = ViolationCode("kortex.server.tls-disabled")

    /**
     * An IPC listener names no address.
     *
     * @since 1.0.0
     */
    public val MISSING_ADDRESS: ViolationCode = ViolationCode("kortex.server.missing-address")

    /**
     * A standard addon is exposed on no kind of listener.
     *
     * @since 1.0.0
     */
    public val NO_EXPOSURE: ViolationCode = ViolationCode("kortex.server.no-exposure")

    /**
     * A listener of the section `server` has a port outside 1 to 65535.
     *
     * @since 1.0.0
     */
    public val INVALID_PORT: ViolationCode = ViolationCode("kortex.server.invalid-port")

    /**
     * The mesh listener of the section `server` has key material but no trust domain.
     *
     * @since 1.0.0
     */
    public val MISSING_TRUST_DOMAIN: ViolationCode = ViolationCode("kortex.server.missing-trust-domain")

    /**
     * A trust domain of the section `server` is no trust domain.
     *
     * @since 1.0.0
     */
    public val INVALID_TRUST_DOMAIN: ViolationCode = ViolationCode("kortex.server.invalid-trust-domain")

    /**
     * The IPC listener of the section `server` has no name Konnect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_IPC_NAME: ViolationCode = ViolationCode("kortex.server.invalid-ipc-name")

    /**
     * The admission of a listener has a limit, a number of probes or a number of streams out of its bounds.
     *
     * @since 1.0.0
     */
    public val INVALID_ADMISSION: ViolationCode = ViolationCode("kortex.server.invalid-admission")

    /**
     * A setting of the section `server` would have no effect, such as trust domains without key material or anchors of
     * a listener that asks for no client certificate.
     *
     * @since 1.0.0
     */
    public val WITHOUT_EFFECT: ViolationCode = ViolationCode("kortex.server.without-effect")
}
