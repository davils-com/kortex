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

package com.davils.kortex.core.launch.fixture

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FilePermissions
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.write
import com.davils.knot.environment.Environment
import com.davils.knot.environment.environment
import com.davils.kortex.core.launch.internal.Ground
import com.davils.kortex.core.launch.internal.Layout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal const val OWNER_ONLY: Int = 0x180
internal const val SHARED: Int = 0x1A4

internal class MemoryGround(
    override val variables: Map<String, String> = emptyMap(),
    private val isMountable: Boolean = true,
    override val hasPermissions: Boolean = true,
) : Ground {
    private var mounted: FileSystem? = null

    private val files: MutableMap<String, Pair<ByteString, Int>> = linkedMapOf()

    override val environment: Environment = environment { variables(this@MemoryGround.variables) }

    fun file(path: String, content: String, permissions: Int = OWNER_ONLY) {
        files[path] = content.encodeToByteString() to permissions
    }

    fun file(path: String, content: ByteString, permissions: Int = OWNER_ONLY) {
        files[path] = content to permissions
    }

    suspend fun change(path: String, content: String, permissions: Int = OWNER_ONLY) {
        file(path = path, content = content, permissions = permissions)
        mounted?.write(files.entries.single { (name, _) -> name == path })
    }

    override suspend fun fileSystem(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        layout: Layout,
    ): FileSystem {
        require(isMountable) { "The ground cannot mount" }
        val created = fileSystem(scope) {
            layout.layers.forEach { scheme -> mount(scheme) { memory() } }
            if (layout.secrets != null) mount(Layout.SECRETS) { memory() }
            if (layout.schema != null) mount(Layout.SCHEMA) { memory() }
            mount(Layout.STATE) { memory() }
        }
        files.forEach { file -> created.write(file) }
        mounted = created
        return created
    }

    private suspend fun FileSystem.write(file: Map.Entry<String, Pair<ByteString, Int>>) {
        val path = Path.parse(file.key)
        path.parent?.let { parent -> createDirectories(parent) }
        write(path, file.value.first)
        setPermissions(path, FilePermissions(file.value.second))
    }

    private suspend fun FileSystem.createDirectories(path: Path) {
        val parent = path.parent
        if (parent != null && !parent.isRoot) createDirectories(parent)
        createDirectory(path)
    }
}
