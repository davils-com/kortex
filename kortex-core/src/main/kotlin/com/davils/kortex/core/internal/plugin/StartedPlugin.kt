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

package com.davils.kortex.core.internal.plugin

import com.davils.knot.shutdown.ShutdownRegistration
import com.davils.kortex.core.plugin.Pipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

internal class StartedPlugin(
    val assembled: Assembled<*, *>,
    val pipeline: Pipeline,
    private val scope: CoroutineScope,
    private val registration: ShutdownRegistration?,
) {
    fun cancel() {
        scope.cancel()
    }

    fun withdraw() {
        (registration as? ShutdownRegistration.Registered)?.unregister()
        cancel()
    }
}
