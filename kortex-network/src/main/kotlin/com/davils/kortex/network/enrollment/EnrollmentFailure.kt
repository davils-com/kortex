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

/**
 * Why a service did not get a certificate from the authority.
 *
 * @since 1.0.0
 */
public sealed interface EnrollmentFailure {
    /**
     * The authority refused the join token: it is unknown, expired or already used.
     *
     * @since 1.0.0
     */
    public object Refused : EnrollmentFailure {
        override fun toString(): String = "Refused"
    }

    /**
     * The authority refused the request, such as a renewal from a peer that is no service of its trust domain.
     *
     * @since 1.0.0
     */
    public object Denied : EnrollmentFailure {
        override fun toString(): String = "Denied"
    }

    /**
     * The authority could not be reached or proven, such as when its certificate does not chain to the anchors.
     *
     * @since 1.0.0
     */
    public object Unreachable : EnrollmentFailure {
        override fun toString(): String = "Unreachable"
    }

    /**
     * The authority cannot issue now; a later attempt may succeed.
     *
     * @since 1.0.0
     */
    public object Unavailable : EnrollmentFailure {
        override fun toString(): String = "Unavailable"
    }

    /**
     * The authority answered with something that is no certificate for the key of this service.
     *
     * @since 1.0.0
     */
    public object Malformed : EnrollmentFailure {
        override fun toString(): String = "Malformed"
    }

    /**
     * The certificate the authority issued cannot replace the one in use: it names another service, does not lead to
     * the authorities that came with it, is not valid by the clock of the service or no handshake succeeds with it.
     *
     * @since 1.0.0
     */
    public object Unusable : EnrollmentFailure {
        override fun toString(): String = "Unusable"
    }
}
