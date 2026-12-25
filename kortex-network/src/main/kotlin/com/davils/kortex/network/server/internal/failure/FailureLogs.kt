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

package com.davils.kortex.network.server.internal.failure

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kortex.network.internal.Repeats
import com.davils.kortex.network.server.Exposure
import com.davils.kapi.runtime.server.telemetry.ServerEvent as OperationEvent

private const val LISTENER: String = "listener"
private const val OPERATION: String = "kapi.operation"
private const val TYPE: String = "error.type"
private const val OMITTED: String = "omitted"
private const val UNKNOWN: String = "unknown"

internal fun Logger.log(event: OperationEvent, repeats: Repeats) {
    val failed = event as? OperationEvent.Failed ?: return
    val omitted = repeats.omittedOf("$OPERATION ${failed.operation} ${failed.failureType}") ?: return
    error {
        field(name = OPERATION, value = failed.operation)
        field(name = TYPE, value = failed.failureType)
        field(name = OMITTED, value = omitted)
        "A handler of the server failed unexpectedly"
    }
}

internal fun Logger.failed(exposure: Exposure, failureType: String?, message: String, repeats: Repeats) {
    val type = failureType ?: UNKNOWN
    val omitted = repeats.omittedOf("$LISTENER $exposure $message $type") ?: return
    error {
        field(name = LISTENER, value = exposure.name.lowercase())
        field(name = TYPE, value = type)
        field(name = OMITTED, value = omitted)
        message
    }
}
