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

package com.davils.kortex.server.internal.admission

import com.davils.kapi.runtime.server.admission.AdmissionPermit
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class Slots(private val capacity: Int) {
    private val taken: AtomicInt = AtomicInt(0)

    val inUse: Int get() = taken.load()

    fun tryTake(): AdmissionPermit? {
        val after = taken.incrementAndFetch()
        if (after <= capacity) return SlotPermit(taken)
        taken.decrementAndFetch()
        return null
    }

    private class SlotPermit(private val taken: AtomicInt) : AdmissionPermit {
        private val returned: AtomicBoolean = AtomicBoolean(false)

        override fun complete(handlerDuration: Duration, status: Int) {
            giveBack()
        }

        override fun release() {
            giveBack()
        }

        private fun giveBack() {
            if (returned.compareAndSet(expectedValue = false, newValue = true)) taken.decrementAndFetch()
        }
    }
}
