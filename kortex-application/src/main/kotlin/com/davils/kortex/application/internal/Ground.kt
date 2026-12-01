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

package com.davils.kortex.application.internal

import com.davils.knot.environment.Environment
import com.davils.knot.filesystem.core.FileSystem
import com.davils.knot.shutdown.process.ShutdownRuntime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal interface Ground {
    val environment: Environment

    val variables: Map<String, String>

    val runtime: ShutdownRuntime

    suspend fun fileSystem(scope: CoroutineScope, dispatcher: CoroutineDispatcher, layout: Layout): FileSystem
}
