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

package com.davils.kortex.application.fixture

import com.davils.knot.filesystem.core.FileSystem
import com.davils.knot.filesystem.core.file.FilePermissions
import com.davils.knot.filesystem.core.file.getOrNull
import com.davils.knot.filesystem.core.fileSystem
import com.davils.knot.filesystem.core.path.Path
import com.davils.knot.filesystem.core.path.Scheme
import com.davils.knot.filesystem.core.writeText
import com.davils.knot.filesystem.directories.HostPath
import com.davils.knot.filesystem.local.local
import kotlinx.coroutines.coroutineScope
import kotlin.io.path.absolutePathString
import kotlin.io.path.createTempDirectory

internal const val SHARED: Int = 0x1A4
internal const val OWNER_ONLY: Int = 0x180

private val TEST: Scheme = Scheme.of("test")

internal fun directory(): String = createTempDirectory("kortex-application").absolutePathString()

internal suspend fun written(directory: String, name: String, text: String, permissions: Int = SHARED) {
    onDisk(directory) { files ->
        val path = pathOf(name)
        files.writeText(path, text)
        files.setPermissions(path, FilePermissions(permissions))
    }
}

internal suspend fun linked(directory: String, name: String, target: String) {
    onDisk(directory) { files -> files.createSymbolicLink(pathOf(name), target) }
}

internal suspend fun isPresent(directory: String, name: String): Boolean =
    onDisk(directory) { files -> files.stat(pathOf(name)).getOrNull() != null }

private fun pathOf(name: String): Path = Path.parse("test://$name")

private suspend fun <T> onDisk(directory: String, block: suspend (FileSystem) -> T): T = coroutineScope {
    val files = fileSystem(this) { mount(TEST) { local { root = HostPath.parse(directory) } } }
    val result = block(files)
    files.close()
    result
}
