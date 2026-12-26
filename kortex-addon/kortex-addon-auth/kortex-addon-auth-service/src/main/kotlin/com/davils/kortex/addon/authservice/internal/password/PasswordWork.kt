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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.addon.authservice.internal.password

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.minusAssign

internal class PasswordWork(parallel: Int, waiting: Int) {
    private val permits = Semaphore(parallel)
    private val limit = parallel + waiting
    private val admitted = AtomicInt(0)

    suspend fun <T : Any> run(work: suspend () -> T): T? {
        val position = admitted.incrementAndFetch()
        try {
            if (position > limit) return null
            return permits.withPermit { work() }
        } finally {
            admitted -= 1
        }
    }
}
