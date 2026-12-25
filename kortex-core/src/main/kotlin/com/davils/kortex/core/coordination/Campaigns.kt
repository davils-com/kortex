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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.internal.Campaign
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Campaigns for a lease by attempting to take or renew it every third of [ttl]: the leadership is
 * [Leadership.Leading] until two thirds of [ttl] passed since the start of the last attempt that held the lease, and
 * [Leadership.Following] otherwise. The time also runs out while an attempt hangs, which is then given up, and while
 * the machine was suspended, which only [clock] shows. A lease the holder holds when the collection ends is released
 * through [release], which gets a third of [ttl] and at most five seconds for it.
 *
 * @param ttl the time to live of the lease.
 * @param timeSource the source of the time that measures how long a tenure is proven.
 * @param clock the time of day, which goes on while the machine is suspended.
 * @param acquire one attempt to take or renew the lease; it is cancelled once it takes too long.
 * @param release releases the tenure of a fence; it must not throw for an expected failure.
 * @return the leadership as it changes, starting with [Leadership.Following].
 * @since 1.0.0
 */
@DavilsInternal
public fun campaigned(
    ttl: Duration,
    timeSource: TimeSource.WithComparableMarks,
    clock: Clock = Clock.System,
    acquire: suspend () -> Acquisition,
    release: suspend (Fence) -> Unit,
): Flow<Leadership> {
    val leaderships = flow {
        val campaign =
            Campaign(ttl = ttl, timeSource = timeSource, clock = clock, acquire = acquire, release = release)
        emit(Leadership.Following)
        try {
            while (true) {
                emit(campaign.attempt())
                campaign.pause()
                emit(campaign.standing())
            }
        } finally {
            withContext(NonCancellable) { campaign.end() }
        }
    }
    return leaderships.distinctUntilChanged()
}
