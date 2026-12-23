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

package com.davils.kortex.core.kontext

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.AddonId
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder

internal class ContainerLog(context: AddonContext) {
    private val logger: Logger = context.logger

    fun opened(settings: KontextConfiguration) {
        write(LogLevel.Debug) {
            field(name = "profile", value = settings.profile.value)
            field(name = "modules", value = settings.modules.size)
            field(name = "bindings", value = settings.bindings.size)
            "The container was opened and holds the instances of its addons"
        }
    }

    fun bindingFailed(addon: AddonId, cause: Throwable) {
        write(LogLevel.Error) {
            field(name = "bound", value = addon.value)
            field(name = "cause", value = cause::class.simpleName.orEmpty())
            "The instance of an addon could not be declared in the container"
        }
    }

    fun closeFailed(instances: Int) {
        write(LogLevel.Warn) {
            field(name = "instances", value = instances)
            "Instances of the container failed to close"
        }
    }

    private inline fun write(level: LogLevel, crossinline event: LogEventBuilder.() -> String) {
        val _ = isolated { logger.log(level) { event() } }
    }
}
