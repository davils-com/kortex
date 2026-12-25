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

import com.davils.katalog.core.file.FileAttributes
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileKind
import com.davils.katalog.core.file.FileOperation
import com.davils.katalog.core.file.FilePermissions
import com.davils.katalog.core.path.RelativePath
import com.davils.katalog.core.provider.FileProvider
import com.davils.katalog.core.provider.PermissionProvider
import com.davils.katalog.core.provider.ProviderResult
import com.davils.katalog.core.provider.getOrNull
import com.davils.katalog.core.provider.map
import com.davils.katalog.directories.HostPath
import com.davils.katalog.local.LocalLimits
import com.davils.katalog.local.LocalProvider

internal class FollowingProvider(private val disk: LocalProvider, private val root: HostPath) :
    PermissionProvider,
    FileProvider by disk {
    override suspend fun attributes(path: RelativePath): ProviderResult<FileAttributes> = followed(path, hops = 0)

    override suspend fun permissions(path: RelativePath): ProviderResult<FilePermissions> =
        attributes(path).map { attributes -> attributes.permissions ?: FilePermissions.NONE }

    override suspend fun setPermissions(path: RelativePath, permissions: FilePermissions): ProviderResult<Unit> =
        ProviderResult.Failure(FileFailure.Unsupported(FileOperation.Write))

    override suspend fun owner(path: RelativePath) = disk.owner(path)

    override fun toString(): String = "FollowingProvider($disk)"

    private tailrec suspend fun followed(path: RelativePath, hops: Int): ProviderResult<FileAttributes> {
        val found = disk.attributes(path)
        val link = found.getOrNull()?.takeIf { attributes -> attributes.kind == FileKind.SymbolicLink }
        val target = link?.let { attributes -> targetOf(path, attributes) }
        val isEnding = link == null || target == null || hops >= LocalLimits.MAX_LINK_HOPS
        if (isEnding) return ended(found = found, isLink = link != null, hops = hops)
        return followed(target, hops + 1)
    }

    private fun ended(
        found: ProviderResult<FileAttributes>,
        isLink: Boolean,
        hops: Int,
    ): ProviderResult<FileAttributes> {
        val isMissing = hops > 0 && (found as? ProviderResult.Failure)?.failure == FileFailure.NotFound
        val refusal = FileFailure.ConfinementBreach.takeIf { isLink }
            ?: FileFailure.Unavailable(MISSING_TARGET).takeIf { isMissing }
        return refusal?.let { failure -> ProviderResult.Failure(failure) } ?: found
    }

    private fun targetOf(path: RelativePath, link: FileAttributes): RelativePath? {
        val text = link.linkTarget.orEmpty()
        val absolute = HostPath.parseOrNull(text) ?: return path.parentOrRoot.resolveOrNull(text)
        return absolute.relativeTo(root)?.let(RelativePath::of)
    }

    companion object {
        const val MISSING_TARGET: String = "the target of the link is missing"
    }
}
