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

package com.davils.kortex.core.extension

import com.davils.kaddon.core.addon.AddonContext
import com.davils.knot.failure.FailureOrigin
import com.davils.kore.core.failure.attempted
import com.davils.kore.kheck.error
import com.davils.kortex.core.internal.startReasonOf

/**
 * Runs the `start` of an addon so that a failure is not reduced to the name of its class.
 *
 * What [block] throws reaches the failure handler of the service, whose log shows as much of it as `failureDetail`
 * allows and whose sinks keep the crash report, and is then thrown on. A [StartRefusedException] and an invalid
 * description also say why they fail in the log of the addon and in the text with which `launch` ends.
 *
 * ```kotlin
 * start { explained { Ledger.connect(settings) } }
 * ```
 *
 * A start that is cancelled or runs into its time limit is no failure of [block] and is not reported.
 *
 * @param I the instance of the addon.
 * @param block starts the addon.
 * @return the instance.
 * @since 1.0.0
 */
public suspend fun <I> AddonContext.explained(block: suspend () -> I): I {
    val started = attempted { block() }
    val cause = started.exceptionOrNull()
    if (cause != null) {
        startReasonOf(cause)?.let { reason -> logger.error { "The addon cannot start: $reason" } }
        val _ = failures.report(cause, FailureOrigin.Startup(id.value))
    }
    return started.getOrThrow()
}
