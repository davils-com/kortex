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

package com.davils.kortex.server.fixture

import com.davils.kortex.core.Rejection
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal class Tally {
    private val servedCalls: AtomicInt = AtomicInt(0)
    private val refusedCalls: AtomicInt = AtomicInt(0)
    private val unmarkedCalls: AtomicInt = AtomicInt(0)

    val served: Int get() = servedCalls.load()

    val refused: Int get() = refusedCalls.load()

    val unmarked: Int get() = unmarkedCalls.load()

    val servedShare: Double get() = served.toDouble() / (served + refused).coerceAtLeast(1)

    fun record(answer: HttpResponse): Boolean {
        val isServed = answer.status == HttpStatusCode.OK
        val isOverload = answer.headers[Rejection.HEADER] == Rejection.Overload.token
        val counter = servedCalls.takeIf { isServed } ?: refusedCalls
        counter.incrementAndFetch()
        if (!isServed && !isOverload) unmarkedCalls.incrementAndFetch()
        return isServed
    }
}
