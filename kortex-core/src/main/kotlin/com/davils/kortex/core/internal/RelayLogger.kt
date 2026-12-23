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

package com.davils.kortex.core.internal

import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class RelayLogger(
    private val relay: LogRelay,
    private val path: List<String>,
    override val name: LoggerName = LoggerName.ROOT,
) : Logger {
    private val resolved: AtomicReference<Resolved?> = AtomicReference(null)

    override fun isEnabled(level: LogLevel): Boolean {
        val root = relay.root ?: return level != LogLevel.Off
        return loggerIn(root).isEnabled(level)
    }

    override fun emit(level: LogLevel, event: LogEvent) {
        val root = relay.root
        if (root == null) relay.keep(LogRelay.EarlyRecord(path = path, level = level, event = event))
        if (root != null) loggerIn(root).emit(level, event)
    }

    override fun child(name: String): Logger =
        RelayLogger(relay = relay, path = path + name, name = this.name.child(name))

    override fun toString(): String = "RelayLogger($name)"

    private fun loggerIn(root: Logger): Logger {
        val known = resolved.load()
        if (known != null && known.root === root) return known.logger
        val logger = isolated { LogRelay.loggerOf(root, path) }.getOrDefault(Logger.None)
        resolved.store(Resolved(root = root, logger = logger))
        return logger
    }

    private class Resolved(val root: Logger, val logger: Logger)
}
