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

package com.davils.kortex.addon.filesystem.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.mount.Mount
import com.davils.katalog.core.mount.MountSource
import com.davils.katalog.directories.HostPath
import com.davils.katalog.files.Disk
import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.FilePath
import com.davils.katalog.files.access
import com.davils.katalog.files.info
import com.davils.katalog.files.realPath
import com.davils.katalog.local.LocalProvider
import com.davils.katalog.local.LocalProviderConfiguration
import com.davils.katalog.local.SymbolicLinkPolicy
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.CoroutineDispatcher

internal class Survey(dispatcher: CoroutineDispatcher) {
    private val disk: Disk = Disk(dispatcher)

    suspend fun placesOf(files: FileSystem): List<MountPlace> = files.mounts.flatMap { mount ->
        val sources = listOf(mount.configuration.source).filterIsInstance<MountSource.Provider>()
        val providers = sources.map(MountSource.Provider::provider)
        val local = providers.filterIsInstance<LocalProvider>().map(LocalProvider::configuration)
        local.mapNotNull { configuration -> configuration.root?.let { root -> placeOf(mount, configuration, root) } }
    }

    suspend fun realPathsOf(directories: List<String>): List<FilePath> =
        directories.map { directory -> disk.directory(directory).realPath() }

    private suspend fun placeOf(mount: Mount, configuration: LocalProviderConfiguration, root: HostPath): MountPlace {
        val directory = disk.directory(root.toFilePath())
        val access = directory.access()
        return MountPlace(
            name = mount.scheme.value,
            real = realPathOf(directory),
            mode = modeOf(directory),
            isReachable = access.isReadable && access.isExecutable,
            isAlterable = access.isWritable,
            isWritable = !mount.isReadOnly,
            isLeaving = configuration.symbolicLinks == SymbolicLinkPolicy.Follow,
        )
    }

    private suspend fun realPathOf(directory: DiskDirectory): FilePath? {
        val found = attempted { directory.realPath().takeIf { directory.info().isDirectory } }
        return found.getOrNull()
    }

    private suspend fun modeOf(directory: DiskDirectory): Int? =
        attempted { directory.info().permissions?.mode }.getOrNull()
}
