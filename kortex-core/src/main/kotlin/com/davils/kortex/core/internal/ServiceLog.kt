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

package com.davils.kortex.core.internal

import com.davils.kaddon.core.Host
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder

private const val NAME: String = "kortex.service"

internal class ServiceLog(root: Logger) {
    private val logger: Logger = root.child(NAME)

    fun assembled(host: Host, isBound: Boolean) {
        write(LogLevel.Info) {
            field(name = "service", value = host.identity.name)
            field(name = "version", value = host.identity.version.toString())
            field(name = "addons", value = host.handles.value.size - OWN_ADDONS)
            field(name = "process", value = isBound)
            "The service was assembled"
        }
    }

    fun dropped(records: Int) {
        write(LogLevel.Warn) {
            field(name = "records", value = records)
            "Records were dropped before the logging opened"
        }
    }

    fun processFailed(cause: Throwable) {
        write(LogLevel.Warn) {
            field(name = "cause", value = cause::class.simpleName.orEmpty())
            "The tie to the process failed while the service let go of it"
        }
    }

    fun sinkFailed(addon: String, cause: String) {
        write(LogLevel.Warn) {
            field(name = "addon", value = addon)
            field(name = "cause", value = cause)
            "The failure sink of an addon did not write a crash report"
        }
    }

    private inline fun write(level: LogLevel, crossinline event: LogEventBuilder.() -> String) {
        val _ = isolated { logger.log(level) { event() } }
    }

    private companion object {
        const val OWN_ADDONS: Int = 1
    }
}
