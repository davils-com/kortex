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
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

internal suspend fun checkDirectories(fileSystem: FileSystem, layout: Layout, findings: Findings) {
    layout.configs.forEachIndexed { index, directory ->
        val isMissing = fileSystem.isMissing(Path.parse("${Layout.CONFIG}$index://"))
        if (isMissing) findings.error("--config #${index + 1} ${SafeText.quoted(directory)}: $MISSING")
    }
    val secrets = layout.secrets ?: return
    val isMissing = fileSystem.isMissing(Layout.SECRETS_ROOT)
    if (isMissing) findings.error("--secrets ${SafeText.quoted(secrets)}: $MISSING")
}

private const val MISSING: String = "the directory is missing"

private suspend fun FileSystem.isMissing(root: Path): Boolean =
    (stat(root) as? FileResult.Failure)?.failure == FileFailure.NotFound
