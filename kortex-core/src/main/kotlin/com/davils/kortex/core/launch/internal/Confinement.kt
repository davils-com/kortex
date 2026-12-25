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

package com.davils.kortex.core.launch.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.file.fold
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.RelativePath

private const val GROUP_AND_OTHERS: Int = 0x3F
private const val LEAVES: String = "is a link that leads out of its directory"
private const val DANGLES: String = "is a link whose target is missing"
private const val SHOWS: String = "may be read by others than its owner"

internal suspend fun FileSystem.linkProblemOf(path: Path): String? {
    val failure = (stat(path) as? FileResult.Failure)?.failure
    val isDangling = failure is FileFailure.Unavailable && failure.reason == FollowingProvider.MISSING_TARGET
    return LEAVES.takeIf { failure == FileFailure.ConfinementBreach } ?: DANGLES.takeIf { isDangling }
}

internal suspend fun FileSystem.privacyProblemOf(path: Path): String? {
    val isExposed = stat(path).getOrNull() != null && !isOwnerOnly(path)
    return SHOWS.takeIf { isExposed }
}

internal suspend fun FileSystem.isOwnerOnly(path: Path): Boolean = permissions(path).fold(
    onSuccess = { permissions -> permissions.bits and GROUP_AND_OTHERS == 0 },
    onFailure = { false },
)

internal fun Path.below(name: String): Path? {
    val relative = RelativePath.parseOrNull(name)?.takeIf { found -> !found.isEmpty } ?: return null
    return resolve(relative)
}
