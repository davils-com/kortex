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

package com.davils.kortex.addon.filesystem.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import kotlinx.coroutines.CompletableDeferred

internal class MountHealth(private val files: CompletableDeferred<FileSystem>) : HealthIndicator {
    override suspend fun check(): Health {
        val opened = files.await()
        val roots = opened.mounts.map { mount -> Path.parse("${mount.scheme}://") }
        val isUnreachable = roots.any { root -> opened.stat(root) is FileResult.Failure }
        val down = Health.down(ReasonCode.StateMatched).takeIf { isUnreachable }
        return down ?: opened.check()
    }
}
