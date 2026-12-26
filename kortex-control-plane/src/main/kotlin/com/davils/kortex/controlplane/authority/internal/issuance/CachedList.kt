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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.attempt
import kotlinx.io.bytestring.ByteString
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class CachedList(private val client: EtcdClient, private val timeSource: TimeSource.WithComparableMarks) {
    @Volatile
    private var kept: Pair<ByteString, ComparableTimeMark>? = null

    suspend fun latest(): Outcome<ByteString?, EtcdFailure> {
        val fresh = kept?.takeIf { (_, readAt) -> readAt.elapsedNow() < LIFETIME }
        return fresh?.let { (list, _) -> Outcome.Success(list) } ?: read()
    }

    private suspend fun read(): Outcome<ByteString?, EtcdFailure> {
        val readAt = timeSource.markNow()
        val found = attempt {
            client.kv
                .get(Paths.crl)
                .kvs
                .firstOrNull()
        }
        val list = found.getOrNull()?.value
        kept = list?.let { read -> read to readAt }
        return found.map { value -> value?.value }
    }

    companion object {
        val LIFETIME: Duration = 5.seconds
    }
}
