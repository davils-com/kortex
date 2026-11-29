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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the store of a service: its quota, its history, its leases, its watches and who may use it over the
 * network.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class StoreBuilder internal constructor() : ValidatingBuilder<StoreConfiguration>() {
    private var access: Access = Access(emptyList())

    override val subject: String get() = "store"

    /**
     * The most bytes the store keeps, between [MIN_QUOTA_BYTES] and [MAX_QUOTA_BYTES]; [DEFAULT_QUOTA_BYTES] by
     * default. A write past it is refused, deletes and compactions still pass.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var quotaBytes: Long = DEFAULT_QUOTA_BYTES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many revisions of history the store keeps at least, between 1 and [MAX_RETENTION]; [DEFAULT_RETENTION] by
     * default. Once twice as many have passed, the store compacts the older ones by itself.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var retention: Long = DEFAULT_RETENTION
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most leases, between 1 and [MAX_LEASES]; [DEFAULT_LEASES] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxLeases: Int = DEFAULT_LEASES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most open watches, between 1 and [MAX_WATCHERS]; [DEFAULT_WATCHERS] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxWatchers: Int = DEFAULT_WATCHERS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most events a watch may fall behind before it is ended, between 1 and [MAX_WATCH_BUFFER];
     * [DEFAULT_WATCH_BUFFER] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var watchBuffer: Int = DEFAULT_WATCH_BUFFER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the store ends the leases whose time passed, between [MIN_LEASE_CHECK] and [MAX_LEASE_CHECK];
     * [DEFAULT_LEASE_CHECK] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var leaseCheck: Duration = DEFAULT_LEASE_CHECK
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a call of a replicated store waits for its group to have a leader that takes it, between zero and
     * [MAX_LEADER_WAIT]; [DEFAULT_LEADER_WAIT] by default. Only calls that provably never took effect are tried again
     * meanwhile, with a growing pause; once the time is up they fail with [StoreFailure.Unavailable].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var leaderWait: Duration = DEFAULT_LEADER_WAIT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the store keeps its keys in the Raft group of the service, so that every member of the group holds them
     * and a majority must take every write; false by default, which keeps them in this service alone. A replicated
     * store needs the plugin `Raft` and a quota of at most [MAX_REPLICATED_QUOTA_BYTES].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isReplicated: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes who may do what in the store over the network; without it, nobody may.
     *
     * @param block the access.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun access(block: AccessBuilder.() -> Unit) {
        nested(builder = AccessBuilder(), property = ::access, block = block)?.let { described -> access = described }
    }

    override fun assemble(): StoreConfiguration = StoreConfiguration(
        quotaBytes = quotaBytes,
        retention = retention,
        maxLeases = maxLeases,
        maxWatchers = maxWatchers,
        watchBuffer = watchBuffer,
        leaseCheck = leaseCheck,
        access = access,
        isReplicated = isReplicated,
        leaderWait = leaderWait,
    )

    /**
     * The defaults and limits of the store.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The quota unless another is set: 64 MiB.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_QUOTA_BYTES: Long = 67_108_864L

        /**
         * The smallest quota: 1 MiB.
         *
         * @since 1.0.0
         */
        public const val MIN_QUOTA_BYTES: Long = 1_048_576L

        /**
         * The largest quota: 8 GiB.
         *
         * @since 1.0.0
         */
        public const val MAX_QUOTA_BYTES: Long = 8_589_934_592L

        /**
         * The most bytes a replicated store keeps, so that its snapshot fits into one snapshot of Raft: 128 MiB.
         *
         * @since 1.0.0
         */
        public const val MAX_REPLICATED_QUOTA_BYTES: Long = 134_217_728L

        /**
         * How long a call of a replicated store waits for a leader unless another duration is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEADER_WAIT: Duration = 5.seconds

        /**
         * The longest a call of a replicated store waits for a leader.
         *
         * @since 1.0.0
         */
        public val MAX_LEADER_WAIT: Duration = 1.minutes

        /**
         * The retention unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_RETENTION: Long = 10_000L

        /**
         * The longest retention.
         *
         * @since 1.0.0
         */
        public const val MAX_RETENTION: Long = 10_000_000L

        /**
         * The most leases unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_LEASES: Int = 10_000

        /**
         * The most leases that may be set.
         *
         * @since 1.0.0
         */
        public const val MAX_LEASES: Int = 1_000_000

        /**
         * The most watches unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_WATCHERS: Int = 1_024

        /**
         * The most watches that may be set.
         *
         * @since 1.0.0
         */
        public const val MAX_WATCHERS: Int = 100_000

        /**
         * The buffer of a watch unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_WATCH_BUFFER: Int = 1_024

        /**
         * The largest buffer of a watch.
         *
         * @since 1.0.0
         */
        public const val MAX_WATCH_BUFFER: Int = 65_536

        /**
         * How often leases are checked unless another interval is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_LEASE_CHECK: Duration = 500.milliseconds

        /**
         * The shortest interval of the lease check.
         *
         * @since 1.0.0
         */
        public val MIN_LEASE_CHECK: Duration = 10.milliseconds

        /**
         * The longest interval of the lease check.
         *
         * @since 1.0.0
         */
        public val MAX_LEASE_CHECK: Duration = 10.seconds
    }
}
