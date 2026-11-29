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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * How the store of a service keeps its keys, as [StoreBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property quotaBytes the most bytes of keys and values the store keeps, its history included.
 * @property retention how many revisions of history the store keeps at least before it compacts by itself.
 * @property maxLeases the most leases.
 * @property maxWatchers the most open watches.
 * @property watchBuffer the most events a watch may fall behind before it is ended.
 * @property leaseCheck how often the store ends the leases whose time passed.
 * @property access who may do what over the network.
 * @property isReplicated whether the store keeps its keys in the Raft group of the service.
 * @property leaderWait how long a call of a replicated store waits for a leader.
 * @since 1.0.0
 */
public class StoreConfiguration internal constructor(
    public val quotaBytes: Long,
    public val retention: Long,
    public val maxLeases: Int,
    public val maxWatchers: Int,
    public val watchBuffer: Int,
    public val leaseCheck: Duration,
    public val access: Access,
    public val isReplicated: Boolean,
    public val leaderWait: Duration,
) : Validatable {
    override fun ValidationScope.validate() {
        if (quotaBytes !in StoreBuilder.MIN_QUOTA_BYTES..StoreBuilder.MAX_QUOTA_BYTES) fail(::quotaBytes, RANGE, CODE)
        if (retention !in 1L..StoreBuilder.MAX_RETENTION) fail(::retention, RANGE, CODE)
        if (maxLeases !in 1..StoreBuilder.MAX_LEASES) fail(::maxLeases, RANGE, CODE)
        if (maxWatchers !in 1..StoreBuilder.MAX_WATCHERS) fail(::maxWatchers, RANGE, CODE)
        if (watchBuffer !in 1..StoreBuilder.MAX_WATCH_BUFFER) fail(::watchBuffer, RANGE, CODE)
        val isCheckFitting = leaseCheck >= StoreBuilder.MIN_LEASE_CHECK && leaseCheck <= StoreBuilder.MAX_LEASE_CHECK
        if (!isCheckFitting) fail(::leaseCheck, RANGE, CODE)
        val isReplicable = !isReplicated || quotaBytes <= StoreBuilder.MAX_REPLICATED_QUOTA_BYTES
        if (!isReplicable) fail(::quotaBytes, "is too large for a replicated store", CODE)
        val isWaitFitting = !leaderWait.isNegative() && leaderWait <= StoreBuilder.MAX_LEADER_WAIT
        if (!isWaitFitting) fail(::leaderWait, RANGE, CODE)
    }

    override fun toString(): String =
        "StoreConfiguration(quotaBytes=$quotaBytes, retention=$retention, replicated=$isReplicated, $access)"

    private companion object {
        private const val RANGE: String = "is out of its range"
        private val CODE = ViolationCodes.OUT_OF_RANGE
    }
}
