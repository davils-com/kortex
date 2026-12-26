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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileException
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.log.fileSystemLogging
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.directories.HostPath
import com.davils.katalog.local.SymbolicLinkPolicy
import com.davils.katalog.local.local
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.filesystem.FileSystemConfiguration
import com.davils.kortex.addon.filesystem.MountAccess
import com.davils.kortex.addon.filesystem.MountEvent
import com.davils.kortex.addon.filesystem.MountModel
import com.davils.kortex.addon.filesystem.MountWriters
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import com.davils.katalog.core.FileSystemBuilder as KatalogBuilder

internal suspend fun AddonContext.opened(
    settings: FileSystemConfiguration,
    announced: HeldEvents<MountEvent>,
): FileSystem {
    val files = mounted(settings)
    var isAdmitted = false
    try {
        val survey = Survey(dispatcher)
        val places = survey.placesOf(files)
        val guarded = survey.realPathsOf(settings.protected)
        val problems = places.mapNotNull { place ->
            place.problemOf(writers = settings.writersOf(place.name), guarded = guarded, others = places)
        }
        if (problems.isNotEmpty()) throw StartRefusedException(problems.joinToString("; "))
        places.mapNotNull(MountPlace::event).forEach(announced::send)
        isAdmitted = true
    } finally {
        if (!isAdmitted) withContext(NonCancellable) { files.close() }
    }
    return files
}

private fun FileSystemConfiguration.writersOf(name: String): MountWriters {
    val expected = mounts.mapValues { (_, mount) -> mount.writers }
    return expected.getOrDefault(name, MountWriters.Owner)
}

private suspend fun AddonContext.mounted(settings: FileSystemConfiguration): FileSystem {
    val context = this
    return try {
        fileSystem(scope) {
            timeSource = context.timeSource
            entropy = context.entropy
            tracer = context.tracer
            events = context.events
            meters = context.meters
            logging = fileSystemLogging { logger = context.logger }
            settings.mounts.forEach { (name, mount) -> attach(name, mount, dispatcher) }
            settings.refinements.forEach { refine -> refine() }
        }
    } catch (refused: FileException) {
        val mount = refused.path.scheme
        throw StartRefusedException("The mount $mount cannot be opened (${refused.failure})", refused)
    }
}

private fun KatalogBuilder.attach(name: String, model: MountModel, dispatcher: CoroutineDispatcher) {
    mount(Scheme.of(name)) {
        isReadOnly = model.access == MountAccess.ReadOnly
        isWatched = model.isWatched
        timeout = model.timeout
        limits {
            maxFileSize = model.maxFileSize
            maxEntries = model.maxEntries
        }
        local {
            root = HostPath.parse(model.directory)
            symbolicLinks = linksOf(model)
            isOwnerOnly = model.isOwnerOnly
            context = dispatcher
        }
    }
}

private fun linksOf(model: MountModel): SymbolicLinkPolicy =
    SymbolicLinkPolicy.FollowInsideRoot.takeIf { model.isLinkFollowed } ?: SymbolicLinkPolicy.DoNotFollow
