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
import com.davils.knot.filesystem.core.fileSystem
import com.davils.knot.filesystem.core.memory.memory
import com.davils.knot.filesystem.core.mount.MountBuilder
import com.davils.knot.filesystem.directories.HostPath
import com.davils.knot.filesystem.local.SymbolicLinkPolicy
import com.davils.knot.filesystem.local.local
import com.davils.knot.shutdown.process.ShutdownRuntime
import com.davils.kore.core.processEnvironment
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.io.path.Path
import kotlin.io.path.absolute

internal object LocalGround : Ground {
    override val environment: Environment get() = Environment.SYSTEM

    override val variables: Map<String, String> get() = processEnvironment()

    override val runtime: ShutdownRuntime get() = ShutdownRuntime.Jvm

    override suspend fun fileSystem(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        layout: Layout,
    ): FileSystem = fileSystem(scope) {
        layout.layers.zip(layout.configs).forEach { (scheme, directory) ->
            mount(scheme) { confined(directory = directory, dispatcher = dispatcher, isWritable = false) }
        }
        layout.secrets?.let { directory ->
            mount(Layout.SECRETS) { confined(directory = directory, dispatcher = dispatcher, isWritable = false) }
        }
        layout.schema?.let { directory ->
            mount(Layout.SCHEMA) { confined(directory = directory, dispatcher = dispatcher, isWritable = true) }
        }
        mount(Layout.STATE) { memory() }
    }

    private fun MountBuilder.confined(directory: String, dispatcher: CoroutineDispatcher, isWritable: Boolean) {
        val absolute = Path(directory).absolute()
        isReadOnly = !isWritable
        local {
            root = HostPath.parse(absolute.toString())
            symbolicLinks = SymbolicLinkPolicy.FollowInsideRoot
            isRootCreated = isWritable
            context = dispatcher
        }
    }
}
