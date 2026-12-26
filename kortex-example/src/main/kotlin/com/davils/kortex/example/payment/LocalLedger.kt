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

package com.davils.kortex.example.payment

import com.davils.kore.core.identity.UuidV7
import com.davils.kortex.example.payment.api.model.PaymentOrder
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

internal class LocalLedger(private val clock: Clock = Clock.System) : Ledger {
    private val lock = Mutex()
    private val entries: MutableMap<String, Entry> = mutableMapOf()

    override suspend fun book(key: String, order: PaymentOrder): Entry = lock.withLock {
        check(key !in entries) { "The payment was booked before" }
        val entry = Entry(id = UuidV7.random().toString(), order = order, bookedAt = clock.now())
        entries[key] = entry
        entry
    }

    override suspend fun find(key: String): Entry? = lock.withLock { entries[key] }

    override fun toString(): String = "LocalLedger(${entries.size})"
}
