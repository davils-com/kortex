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

package com.davils.kortex.addon.postgres.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.readBytes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.text.SafeText
import com.davils.kortex.addon.postgres.MigrationsConfiguration
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.migration.Migration
import com.davils.kostgres.migration.MigrationSource
import kotlinx.io.bytestring.ByteString

private const val MAX_SCRIPTS: Int = 4_096
private const val EXTENSION: String = ".sql"

internal class Scripts(private val files: FileSystem, private val described: MigrationsConfiguration) {
    suspend fun source(): MigrationSource? {
        val mount = described.mount ?: return null
        val isMounted = files.mount(Scheme.of(mount)) != null
        if (!isMounted) refuse("The migrations name the mount $mount, which does not exist")
        val directory = Path.parse("$mount://${described.directory}")
        val listed = when (val found = files.list(directory)) {
            is FileResult.Success -> found.value
            is FileResult.Failure -> refuse("The directory $directory of the migrations cannot be read")
        }
        val names = listed.map { entry -> entry.path }.filter { path -> "$path".endsWith(EXTENSION) }
        if (names.size > MAX_SCRIPTS) refuse("The directory $directory holds more than $MAX_SCRIPTS migrations")
        val migrations = names.map { path -> migrationOf(path) }.immutableList()
        return MigrationSource { migrations }
    }

    private suspend fun migrationOf(path: Path): Migration {
        val name = "$path".substringAfterLast('/')
        val shown = SafeText.quoted(name)
        val match = pattern.matchEntire(name) ?: refuse("The migration $shown is not named $NAMING")
        val script = when (val read = files.readBytes(path)) {
            is FileResult.Success -> textOf(read.value) ?: refuse("The migration $shown is not UTF-8 text")
            is FileResult.Failure -> refuse("The migration $shown cannot be read")
        }
        val (version, description) = match.destructured
        val built = isolated {
            Migration(
                version = version.replace(oldChar = '_', newChar = '.'),
                description = description.replace(oldChar = '_', newChar = ' '),
                script = script,
            )
        }
        return built.getOrNull() ?: refuse("The migration $shown is not named $NAMING")
    }

    private fun textOf(bytes: ByteString): String? {
        val decoded = isolated { bytes.toByteArray().decodeToString(throwOnInvalidSequence = true) }
        return decoded.getOrNull()
    }

    private fun refuse(reason: String): Nothing = throw StartRefusedException(reason)

    private companion object {
        const val NAMING: String = "V<version>__<description>.sql"
        val pattern: Regex = Regex("V([0-9][0-9._]*?)__(.+)\\.sql")
    }
}
