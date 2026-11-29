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

package com.davils.kortex.store

import com.davils.kore.core.outcome.Outcome
import kotlin.time.Duration

/**
 * The leases of the store: a key bound to a lease is deleted when the lease is revoked or its time to live passes
 * without a keep-alive.
 *
 * Every call suspends and returns its failures as values. Implementations are thread-safe.
 *
 * @since 1.0.0
 */
public interface LeaseClient {
    /**
     * Grants a lease.
     *
     * @param ttl the time to live, between [Limits.MIN_LEASE_TTL] and [Limits.MAX_LEASE_TTL].
     * @return the lease, [StoreFailure.InvalidTtl] or [StoreFailure.TooManyLeases].
     * @since 1.0.0
     */
    public suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure>

    /**
     * Keeps a lease alive for its time to live from now.
     *
     * @param lease the lease.
     * @return the lease, or [StoreFailure.LeaseNotFound].
     * @since 1.0.0
     */
    public suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure>

    /**
     * Revokes a lease and deletes every key bound to it, at one revision.
     *
     * @param lease the lease.
     * @return the revision of the store afterwards, or [StoreFailure.LeaseNotFound].
     * @since 1.0.0
     */
    public suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure>

    /**
     * Reads a lease.
     *
     * @param lease the lease.
     * @return the lease, or [StoreFailure.LeaseNotFound].
     * @since 1.0.0
     */
    public suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure>
}
