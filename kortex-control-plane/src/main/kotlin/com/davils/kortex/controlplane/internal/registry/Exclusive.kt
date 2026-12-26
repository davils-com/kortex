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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal class Exclusive<T>(
    private val client: EtcdClient,
    private val kind: Kind<T>,
    private val resources: Resources<T>,
    private val isClashing: (T, T) -> Boolean,
) {
    private val key: ByteString = "$ROOT${kind.name.value}".encodeToByteString()

    suspend fun put(resource: T): Outcome<T, ControlPlaneFailure> {
        var attempts = 0
        var written = attempted(resource)
        while (written == null && attempts < MAX_RETRIES) {
            attempts += 1
            written = attempted(resource)
        }
        return written ?: Outcome.Failure(ControlPlaneFailure.Unavailable)
    }

    private suspend fun attempted(resource: T): Outcome<T, ControlPlaneFailure>? {
        val guard = guard()
        val put = guard.flatMap { held -> checked(resource, held) }
        val isRefused = put.failureOrNull() == ControlPlaneFailure.Conflict
        val isMoved = isRefused && guard().getOrNull()?.revision != guard.getOrNull()?.revision
        return put.takeUnless { isMoved }
    }

    private suspend fun checked(resource: T, guard: Guard): Outcome<T, ControlPlaneFailure> =
        resources.list().flatMap { listed ->
            val name = kind.nameOf(resource)
            val others = listed.items.filter { other -> kind.nameOf(other) != name }
            val isAlone = others.none { other -> isClashing(resource, other) }
            Outcome.Failure(ControlPlaneFailure.Conflict).takeUnless { isAlone }
                ?: resources.put(resource = resource, guard = guard)
        }

    private suspend fun guard(): Outcome<Guard, ControlPlaneFailure> {
        val found = attempt {
            client.kv
                .get(key)
                .kvs
                .firstOrNull()
        }
        return found.then { kept -> Outcome.Success(Guard(key = key, revision = kept?.modRevision ?: 0L)) }
    }

    private companion object {
        private const val ROOT: String = "/kortex/control-plane/guards/"
        private const val MAX_RETRIES: Int = 3
    }
}
