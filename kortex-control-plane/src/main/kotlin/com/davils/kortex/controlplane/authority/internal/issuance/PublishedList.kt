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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.failure.attempted
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.numberOf
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal class PublishedList(private val client: EtcdClient, private val clock: Clock) {
    @Volatile
    private var expiresAt: Instant = clock.now() + GRACE

    val remaining: Duration get() = expiresAt - clock.now()

    val health: Health
        get() = Health.Up.takeIf { remaining.isPositive() } ?: Health.degraded(ReasonCode.Reported)

    suspend fun run(): Nothing {
        while (true) {
            refresh()
            delay(PAUSE)
        }
    }

    suspend fun refresh() {
        attempted {
            val found = client.kv.get(Paths.crlExpiry).kvs
            found.firstOrNull()?.let { kept -> expiresAt = Instant.fromEpochSeconds(numberOf(kept.value)) }
        }
    }

    companion object {
        val GRACE: Duration = 2.minutes
        val PAUSE: Duration = 15.seconds
    }
}
