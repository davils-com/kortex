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

import com.davils.kore.core.outcome.Outcome
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Coordinates the instances of one service: a lease elects one holder at a time, a claim lets the holder of a fence
 * do a piece of work at most once, and records keep small texts that only the holder of a fence writes. Leases,
 * claims and records belong to the service that uses them; no service sees those of another.
 *
 * A mesh provides it through the agent, which speaks to the control plane, and the control plane provides it to its
 * own service directly on etcd; a plugin finds it under [Coordinations]. Every call that reaches the network returns
 * an [Outcome]; a write whose outcome is unknown is reported as [CoordinationFailure.Indeterminate] and never sent
 * twice. Implementations are thread-safe.
 *
 * @since 1.0.0
 */
public interface Coordination {
    /**
     * Campaigns for [lease] as [holder] while the flow is collected: it emits [Leadership.Leading] with the fence of
     * the tenure once the holder holds the lease and [Leadership.Following] while another holder holds it or once the
     * holder can no longer prove within two thirds of [ttl] that it still does. Cancelling the collection releases a
     * lease the holder holds.
     *
     * @param lease the name of the lease: lower-case letters, digits, `.` and `-`, at most 128 characters.
     * @param holder who campaigns, such as the id of an instance: letters, digits, `.`, `_`, `:` and `-`.
     * @param ttl how long the lease outlives a holder that stopped renewing it, between 2 seconds and 5 minutes.
     * @return the leadership of the holder as it changes, starting with [Leadership.Following].
     * @since 1.0.0
     */
    public fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership>

    /**
     * Claims [key] of [lease] once, as long as [fence] still holds the lease; the claim is forgotten after
     * [retention].
     *
     * @param lease the name of the lease.
     * @param fence the fence of the tenure.
     * @param key the key of the work: lower-case letters, digits, `.`, `_` and `-`, at most 128 characters.
     * @param retention how long the claim is kept, between 1 second and 30 days.
     * @return whether the key was claimed now or before, or why the claim was refused.
     * @since 1.0.0
     */
    public suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure>

    /**
     * Reads the record [key] of [lease].
     *
     * @param lease the name of the lease.
     * @param key the key of the record.
     * @return the text of the record, null when there is none, or why it could not be read.
     * @since 1.0.0
     */
    public suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure>

    /**
     * Writes the record [key] of [lease] as long as [fence] still holds the lease.
     *
     * @param lease the name of the lease.
     * @param fence the fence of the tenure.
     * @param key the key of the record.
     * @param value the text, at most 4096 characters.
     * @return nothing, or why the record was not written.
     * @since 1.0.0
     */
    public suspend fun save(lease: String, fence: Fence, key: String, value: String): Outcome<Unit, CoordinationFailure>

    /**
     * Removes the record [key] of [lease] as long as [fence] still holds the lease.
     *
     * @param lease the name of the lease.
     * @param fence the fence of the tenure.
     * @param key the key of the record.
     * @return nothing, or why the record was not removed.
     * @since 1.0.0
     */
    public suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure>
}
