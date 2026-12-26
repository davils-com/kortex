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

package com.davils.kortex.controlplane.authority

/**
 * Why the authority refused a call. Every failure is a value; none carries a token, a key or a name a caller sent.
 *
 * @since 1.0.0
 */
public sealed interface AuthorityFailure {
    /**
     * The certification request cannot be read, its signature does not verify, or the authority may not issue for
     * its key.
     *
     * @since 1.0.0
     */
    public object InvalidRequest : AuthorityFailure {
        override fun toString(): String = "InvalidRequest"
    }

    /**
     * The join token is unknown, expired or already used; which of them is never told.
     *
     * @since 1.0.0
     */
    public object InvalidToken : AuthorityFailure {
        override fun toString(): String = "InvalidToken"
    }

    /**
     * The caller is no service of the trust domain of the authority, or names an identity outside it.
     *
     * @since 1.0.0
     */
    public object Denied : AuthorityFailure {
        override fun toString(): String = "Denied"
    }

    /**
     * The time to live of a join token is out of its range.
     *
     * @since 1.0.0
     */
    public object InvalidTtl : AuthorityFailure {
        override fun toString(): String = "InvalidTtl"
    }

    /**
     * The authority did not issue the certificate to revoke with the key it has now, does not know its serial number,
     * or revoked it already. Certificates of a former key of the authority can no longer be revoked.
     *
     * @since 1.0.0
     */
    public object NotRevocable : AuthorityFailure {
        override fun toString(): String = "NotRevocable"
    }

    /**
     * The authority cannot act now, such as when etcd has no leader or cannot be reached; nothing took effect that the
     * caller could rely on, and the call may be retried.
     *
     * @since 1.0.0
     */
    public object Unavailable : AuthorityFailure {
        override fun toString(): String = "Unavailable"
    }
}
