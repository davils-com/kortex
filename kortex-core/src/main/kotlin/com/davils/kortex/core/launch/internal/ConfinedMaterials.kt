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
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.readBytes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import com.davils.krypt.keystore.material.MaterialSource
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

private const val PRIVATE_KEY: String = "PRIVATE KEY"

internal class ConfinedMaterials(
    private val fileSystem: FileSystem,
    private val root: Path?,
    private val findings: Findings,
) : MaterialSource {
    val secrets: MaterialSource = MaterialSource { ref, maximumBytes -> read(ref, maximumBytes, isSecret = true) }

    override suspend fun read(ref: MaterialRef, maximumBytes: Int): MaterialRead =
        read(ref, maximumBytes, isSecret = false)

    private suspend fun read(ref: MaterialRef, maximumBytes: Int, isSecret: Boolean): MaterialRead {
        val path = root?.below(ref.name) ?: return MaterialRead.Missing
        val problem = fileSystem.linkProblemOf(path)
        problem?.let { found -> refused(ref, found) }
        return MaterialRead.Unavailable.takeIf { problem != null } ?: opened(
            ref = ref,
            path = path,
            maximumBytes = maximumBytes,
            isSecret = isSecret,
        )
    }

    private suspend fun opened(ref: MaterialRef, path: Path, maximumBytes: Int, isSecret: Boolean): MaterialRead {
        val read = fileSystem.readBytes(path = path, length = maximumBytes + 1L)
        val isMissing = (read as? FileResult.Failure)?.failure == FileFailure.NotFound
        val fitting = read.getOrNull()?.takeIf { content -> content.size <= maximumBytes }
        val found = fitting?.let { content ->
            guarded(ref = ref, path = path, bytes = content, isSecret = isSecret)
        }
        return found ?: MaterialRead.Missing.takeIf { isMissing } ?: MaterialRead.Unavailable
    }

    private suspend fun guarded(ref: MaterialRef, path: Path, bytes: ByteString, isSecret: Boolean): MaterialRead {
        val isGuarded = isSecret || PRIVATE_KEY in bytes.decodeToString()
        val problem = fileSystem.privacyProblemOf(path).takeIf { isGuarded }
        problem?.let { found -> refused(ref, found) }
        return MaterialRead.Unavailable.takeIf { problem != null } ?: MaterialRead.Found(bytes)
    }

    private fun refused(ref: MaterialRef, problem: String) {
        findings.error("the key material ${SafeText.quoted(ref.name)} $problem")
    }
}
