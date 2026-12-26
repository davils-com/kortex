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

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The names and durations every implementation of [Coordination] in Kortex accepts, so that all of them refuse the
 * same ones.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object CoordinationNames {
    /**
     * How long a lease outlives a holder that stopped renewing it.
     *
     * @since 1.0.0
     */
    public val ttls: ClosedRange<Duration> = 2.seconds..5.minutes

    /**
     * How long a claim is kept.
     *
     * @since 1.0.0
     */
    public val retentions: ClosedRange<Duration> = 1.seconds..30.days

    /**
     * How many characters a record holds at most.
     *
     * @since 1.0.0
     */
    public const val MAX_VALUE_LENGTH: Int = 4_096

    /**
     * How many records a service keeps at most.
     *
     * @since 1.0.0
     */
    public const val MAX_RECORDS: Int = 1_000

    /**
     * How many claims a service keeps at most.
     *
     * @since 1.0.0
     */
    public const val MAX_CLAIMS: Int = 100_000

    private val leases: Regex = Regex("[a-z0-9]([-a-z0-9.]{0,126}[a-z0-9])?")
    private val keys: Regex = Regex("[a-z0-9]([-a-z0-9._]{0,126}[a-z0-9])?")
    private val holders: Regex = Regex("[A-Za-z0-9._:-]{1,128}")

    /**
     * Whether [name] names a lease.
     *
     * @param name the name.
     * @return `true` for the name of a lease.
     * @since 1.0.0
     */
    public fun isLease(name: String): Boolean = leases.matches(name)

    /**
     * Whether [name] names a claim or a record.
     *
     * @param name the name.
     * @return `true` for the key of a claim or a record.
     * @since 1.0.0
     */
    public fun isKey(name: String): Boolean = keys.matches(name)

    /**
     * Whether a campaign can lead: with a valid lease, a valid holder and a time to live in range.
     *
     * @param lease the name of the lease.
     * @param holder who campaigns.
     * @param ttl how long the lease outlives its holder.
     * @return `true` for a campaign that can lead.
     * @since 1.0.0
     */
    public fun isCampaign(lease: String, holder: String, ttl: Duration): Boolean =
        isLease(lease) && holders.matches(holder) && ttl in ttls
}
