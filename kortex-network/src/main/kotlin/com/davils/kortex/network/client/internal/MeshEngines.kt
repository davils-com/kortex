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

package com.davils.kortex.network.client.internal

import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.TlsContext
import io.ktor.client.engine.HttpClientEngine
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.withLock

@OptIn(ExperimentalAtomicApi::class)
internal class MeshEngines(private val context: TlsContext, private val create: (TlsContext) -> HttpClientEngine) {
    private val lock: ReentrantLock = ReentrantLock()

    private val current: AtomicReference<MeshEngine> = AtomicReference(created(generation = 0L))

    fun engine(): MeshEngine {
        val known = current.load()
        val isCurrent = known.identity === identityNow()
        if (!isCurrent) replace(known)
        return current.load()
    }

    fun replace(known: MeshEngine) {
        lock.withLock {
            if (current.load() === known) current.store(created(known.generation + 1L))
        }
    }

    fun close() {
        current.load().engine.close()
    }

    private fun identityNow(): Identity? = context.keyManager.identities.firstOrNull()

    private fun created(generation: Long): MeshEngine =
        MeshEngine(identity = identityNow(), engine = create(context), generation = generation)
}
