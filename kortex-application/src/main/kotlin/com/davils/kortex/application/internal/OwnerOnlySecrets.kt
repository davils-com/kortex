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

import com.davils.knot.configuration.core.secret.SecretResolution
import com.davils.knot.configuration.core.secret.SecretResolver
import com.davils.knot.configuration.store.FILE_SCHEME
import com.davils.knot.configuration.store.fileSecrets
import com.davils.knot.filesystem.core.FileSystem
import com.davils.knot.filesystem.core.file.getOrNull
import com.davils.knot.filesystem.core.path.Path

internal class OwnerOnlySecrets(private val fileSystem: FileSystem, private val root: Path) : SecretResolver {
    private val files: SecretResolver = fileSecrets(fileSystem = fileSystem, root = root)

    override val scheme: String get() = FILE_SCHEME

    override suspend fun resolve(locator: String): SecretResolution {
        val path = root.below(locator)
        val isPresent = path != null && fileSystem.stat(path).getOrNull() != null
        val isExposed = path != null && isPresent && !fileSystem.isOwnerOnly(path)
        return SecretResolution.Failed.takeIf { isExposed } ?: files.resolve(locator)
    }
}
