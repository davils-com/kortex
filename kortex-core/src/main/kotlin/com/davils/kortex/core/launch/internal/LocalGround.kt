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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.launch.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.mount.MountBuilder
import com.davils.katalog.directories.HostPath
import com.davils.katalog.local.LocalProvider
import com.davils.katalog.local.SymbolicLinkPolicy
import com.davils.katalog.local.local
import com.davils.knot.environment.Environment
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.platform.HostPlatform
import com.davils.kore.core.platform.OperatingSystem
import com.davils.kore.core.processEnvironment
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal object LocalGround : Ground {
    override val environment: Environment get() = Environment.SYSTEM

    override val variables: Map<String, String> get() = processEnvironment()

    override val hasPermissions: Boolean get() = tellsReaders(HostPlatform.current())

    override suspend fun fileSystem(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        layout: Layout,
    ): FileSystem = fileSystem(scope) {
        layout.configs.forEachIndexed { index, directory ->
            val host = hostPathOf(option = "--config #${index + 1}", directory = directory)
            mount(layout.layers[index]) { confined(host = host, dispatcher = dispatcher, isWritable = false) }
        }
        layout.secrets?.let { directory ->
            val host = hostPathOf(option = "--secrets", directory = directory)
            mount(Layout.SECRETS) { confined(host = host, dispatcher = dispatcher, isWritable = false) }
        }
        layout.schema?.let { directory ->
            val host = hostPathOf(option = "--schema", directory = directory)
            mount(Layout.SCHEMA) { confined(host = host, dispatcher = dispatcher, isWritable = true) }
        }
        mount(Layout.STATE) { memory() }
    }

    fun tellsReaders(platform: HostPlatform?): Boolean = platform?.operatingSystem != OperatingSystem.Windows

    private fun MountBuilder.confined(host: HostPath, dispatcher: CoroutineDispatcher, isWritable: Boolean) {
        isReadOnly = !isWritable
        local {
            root = host
            symbolicLinks = SymbolicLinkPolicy.FollowInsideRoot
            isRootCreated = isWritable
            context = dispatcher
        }
        val disk = provider
        if (isWritable || disk !is LocalProvider) return
        provider = FollowingProvider(disk = disk, root = host)
    }
}
