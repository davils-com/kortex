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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Etcd] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * No client is described.
     *
     * @since 1.0.0
     */
    public val MISSING_CLIENT: ViolationCode = ViolationCode("kortex.etcd.missing-client")

    /**
     * No TLS context is set; etcd is reached only over TLS.
     *
     * @since 1.0.0
     */
    public val TLS_REQUIRED: ViolationCode = ViolationCode("kortex.etcd.tls-required")

    /**
     * The TLS context does not fit a client of etcd: it is not of the client role, trusts the trust store of the
     * JDK, verifies neither the host name nor the peer, offers no h2 or lacks the identity certificate authentication
     * needs.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kortex.etcd.tls-mismatch")

    /**
     * The key the start reads is empty.
     *
     * @since 1.0.0
     */
    public val INVALID_PROBE: ViolationCode = ViolationCode("kortex.etcd.invalid-probe")

    /**
     * The name of the health indicator is not a name kollect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.etcd.invalid-name")

    /**
     * The section `etcd` names no member.
     *
     * @since 1.0.0
     */
    public val MISSING_ENDPOINTS: ViolationCode = ViolationCode("kortex.etcd.missing-endpoints")

    /**
     * The section `etcd` sets a password without a user.
     *
     * @since 1.0.0
     */
    public val MISSING_USER: ViolationCode = ViolationCode("kortex.etcd.missing-user")

    /**
     * A member of the section `etcd` is no URL.
     *
     * @since 1.0.0
     */
    public val INVALID_ENDPOINT: ViolationCode = ViolationCode("kortex.etcd.invalid-endpoint")

    /**
     * A timeout of the client is not positive or not finite.
     *
     * @since 1.0.0
     */
    public val INVALID_TIMEOUT: ViolationCode = ViolationCode("kortex.etcd.invalid-timeout")
}
