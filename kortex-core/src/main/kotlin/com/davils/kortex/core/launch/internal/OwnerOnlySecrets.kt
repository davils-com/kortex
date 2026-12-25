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
import com.davils.katalog.core.path.Path
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.store.FILE_SCHEME
import com.davils.konfig.store.fileSecrets
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

internal class OwnerOnlySecrets(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val findings: Findings,
) : SecretResolver {
    private val files: SecretResolver = fileSecrets(fileSystem = fileSystem, root = root)

    override val scheme: String get() = FILE_SCHEME

    override suspend fun resolve(locator: String): SecretResolution {
        val path = root.below(locator)
        val problem = path?.let { found -> fileSystem.linkProblemOf(found) ?: fileSystem.privacyProblemOf(found) }
        problem?.let { found -> findings.error("the secret file ${SafeText.quoted(locator)} $found") }
        return SecretResolution.Failed.takeIf { problem != null } ?: files.resolve(locator)
    }
}
