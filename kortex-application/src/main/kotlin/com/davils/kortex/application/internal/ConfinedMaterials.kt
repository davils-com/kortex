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

import com.davils.knot.filesystem.core.FileSystem
import com.davils.knot.filesystem.core.file.FileFailure
import com.davils.knot.filesystem.core.file.FileResult
import com.davils.knot.filesystem.core.path.Path
import com.davils.knot.filesystem.core.readBytes
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import com.davils.krypt.keystore.material.MaterialSource
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString

private const val PRIVATE_KEY: String = "PRIVATE KEY"

internal class ConfinedMaterials(private val fileSystem: FileSystem, private val root: Path?) : MaterialSource {
    override suspend fun read(ref: MaterialRef, maximumBytes: Int): MaterialRead {
        val path = root?.below(ref.name) ?: return MaterialRead.Missing
        return when (val read = fileSystem.readBytes(path = path, length = maximumBytes + 1L)) {
            is FileResult.Success -> guarded(path = path, bytes = read.value, maximumBytes = maximumBytes)
            is FileResult.Failure -> missingOrUnavailable(read.failure)
        }
    }

    private suspend fun guarded(path: Path, bytes: ByteString, maximumBytes: Int): MaterialRead {
        val isKey = PRIVATE_KEY in bytes.decodeToString()
        val isExposed = isKey && !fileSystem.isOwnerOnly(path)
        val isRefused = bytes.size > maximumBytes || isExposed
        return MaterialRead.Unavailable.takeIf { isRefused } ?: MaterialRead.Found(bytes)
    }

    private fun missingOrUnavailable(failure: FileFailure): MaterialRead =
        MaterialRead.Missing.takeIf { failure == FileFailure.NotFound } ?: MaterialRead.Unavailable
}
