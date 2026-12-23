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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kortex.core.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.record.LogEvent
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class LogRelay(private val capacity: Int = DEFAULT_CAPACITY) {
    private val guard: Guard = guard()
    private val target: AtomicReference<Logger?> = AtomicReference(null)
    private val early: ArrayDeque<EarlyRecord> = ArrayDeque()
    private var dropped: Int = 0

    val logger: Logger = RelayLogger(relay = this, path = emptyList())

    val root: Logger? get() = target.load()

    fun attach(next: Logger): Int {
        while (true) {
            val waiting = guard.locked { takenOr { target.store(next) } }
            if (waiting.isEmpty()) return guard.locked { dropped.also { dropped = 0 } }
            waiting.forEach { record -> replay(record, next) }
        }
    }

    fun detach() {
        guard.locked {
            early.clear()
            dropped = 0
            target.store(Logger.None)
        }
    }

    fun keep(record: EarlyRecord) {
        val attached = guard.locked {
            val found = target.load()
            if (found == null) add(record)
            found
        }
        attached?.let { found -> replay(record, found) }
    }

    private fun add(record: EarlyRecord) {
        if (early.size >= capacity) {
            dropped += 1
            return
        }
        early += record
    }

    private fun takenOr(settle: () -> Unit): List<EarlyRecord> {
        val waiting = early.toList()
        early.clear()
        if (waiting.isEmpty()) settle()
        return waiting
    }

    private fun replay(record: EarlyRecord, root: Logger) {
        val _ = isolated { loggerOf(root, record.path).emit(record.level, record.event) }
    }

    class EarlyRecord(val path: List<String>, val level: LogLevel, val event: LogEvent)

    companion object {
        const val DEFAULT_CAPACITY: Int = 256

        fun loggerOf(root: Logger, path: List<String>): Logger = path.fold(root) { found, name -> found.child(name) }
    }
}
