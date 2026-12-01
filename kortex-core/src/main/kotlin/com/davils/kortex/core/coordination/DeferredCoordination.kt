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
import com.davils.kore.core.outcome.Outcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration

/**
 * A [Coordination] that a plugin contributes while it sets up and that serves once the plugin started, for the
 * plugins of Kortex; every call waits until then.
 *
 * @param started completes with the coordination once the plugin started.
 * @since 1.0.0
 */
@DavilsInternal
public class DeferredCoordination(private val started: CompletableDeferred<Coordination>) : Coordination {
    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> = flow {
        emitAll(started.await().campaign(lease, holder, ttl))
    }

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> = started.await().claim(
        lease = lease,
        fence = fence,
        key = key,
        retention = retention,
    )

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> =
        started.await().load(lease, key)

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> = started.await().save(lease = lease, fence = fence, key = key, value = value)

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> =
        started.await().remove(lease, fence, key)

    override fun toString(): String = "DeferredCoordination"
}
