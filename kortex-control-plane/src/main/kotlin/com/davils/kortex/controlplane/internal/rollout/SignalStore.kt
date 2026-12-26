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

package com.davils.kortex.controlplane.internal.rollout

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.registryJson
import com.davils.kortex.controlplane.internal.registry.then
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal class SignalStore(private val client: EtcdClient, private val maxSampled: Int = MAX_SAMPLED) {
    suspend fun put(instance: String, lease: Long?, signals: ControlPlaneSignals): Outcome<Unit, ControlPlaneFailure> {
        val encoded = registryJson.encodeToString(ControlPlaneSignals.serializer(), usableOf(signals))
        val value = encoded.encodeToByteString()
        val written = attempt {
            client.kv.put(keyOf(instance), value) { lease?.let { held -> this.lease = held } }
        }
        return written.then { _ -> Outcome.Success(Unit) }
    }

    suspend fun all(): Outcome<Map<String, ControlPlaneSignals>, ControlPlaneFailure> =
        samples().map { found -> found.mapValues { (_, sample) -> sample.signals } }

    suspend fun samples(): Outcome<Map<String, Sample>, ControlPlaneFailure> {
        val listed = attempt {
            val values = client.kv.list(PREFIX) { pageSize = PAGE_SIZE }
            values.take(maxSampled).toList()
        }
        return listed.then { values -> decodedOf(values) }
    }

    private fun decodedOf(values: List<KeyValue>): Outcome<Map<String, Sample>, ControlPlaneFailure> {
        val decoded = values.mapNotNull { found ->
            val signals = isolated {
                registryJson.decodeFromString(
                    ControlPlaneSignals.serializer(),
                    found.value.toByteArray().decodeToString(),
                )
            }
            signals.getOrNull()?.let { read ->
                nameOf(found.key) to Sample(signals = usableOf(read), revision = found.modRevision)
            }
        }
        return Outcome.Success(decoded.toMap())
    }

    private fun keyOf(instance: String): ByteString = (ROOT + instance).encodeToByteString()

    private fun nameOf(key: ByteString): String {
        val text = key.toByteArray().decodeToString()
        return text.removePrefix(ROOT)
    }

    private companion object {
        private const val ROOT: String = "/kortex/registry/signals/"
        private const val MAX_SAMPLED: Int = 100_000
        private const val PAGE_SIZE: Int = 1_000

        private val PREFIX: ByteString = ROOT.encodeToByteString()
    }
}
