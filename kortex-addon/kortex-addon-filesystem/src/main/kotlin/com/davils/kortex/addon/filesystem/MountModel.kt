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

package com.davils.kortex.addon.filesystem

import com.davils.katalog.core.limit.FileLimitsBuilder
import com.davils.katalog.core.limit.FileSystemLimits
import com.davils.katalog.core.mount.MountBuilder
import com.davils.katalog.directories.HostPath
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val RANGE_MESSAGE: String = "is out of range"

/**
 * A directory of the host that a service reaches under a name of its own, which is the scheme of its paths: the mount
 * `exports` holds `exports://2026/report.csv`.
 *
 * A path never leaves its mount: links are followed only inside the directory, and with [isLinkFollowed] off not at
 * all. The directory must exist, because one that is missing is a volume that was not mounted.
 *
 * Immutable and thread-safe.
 *
 * @property directory the absolute directory on the host.
 * @property access what the service may do; [MountAccess.ReadOnly] by default.
 * @property writers who may write to the directory besides the service; [MountWriters.Owner] by default.
 * @property maxFileSize the most bytes one file may have, 64 MiB by default.
 * @property maxEntries the most entries of one directory, 100,000 by default.
 * @property timeout how long one operation may take, 30 seconds by default.
 * @property isLinkFollowed whether links inside the directory are followed, written as `followLinks`; `true` by
 * default.
 * @property isWatched whether changes from outside are observed, written as `watch`; `false` by default.
 * @property isOwnerOnly whether what the service creates may be read by its owner alone, written as `ownerOnly`; `true`
 * by default.
 * @since 1.0.0
 */
@Serializable
public class MountModel(
    public val directory: String,
    public val access: MountAccess = MountAccess.ReadOnly,
    public val writers: MountWriters = MountWriters.Owner,
    public val maxFileSize: Long = FileLimitsBuilder.DEFAULT_MAX_FILE_SIZE,
    public val maxEntries: Int = FileLimitsBuilder.DEFAULT_MAX_ENTRIES,
    @Serializable(with = DurationText::class)
    public val timeout: Duration = MountBuilder.DEFAULT_TIMEOUT,
    @SerialName("followLinks")
    public val isLinkFollowed: Boolean = true,
    @SerialName("watch")
    public val isWatched: Boolean = false,
    @SerialName("ownerOnly")
    public val isOwnerOnly: Boolean = true,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            directory,
            access,
            writers,
            maxFileSize,
            maxEntries,
            timeout,
            isLinkFollowed,
            isWatched,
            isOwnerOnly,
        )

    /**
     * Requires an absolute directory and limits katalog accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isHostPath = HostPath.parseOrNull(directory) != null
        if (!isHostPath) fail(::directory, "must be an absolute directory", ViolationCodes.INVALID_DIRECTORY)
        val isSizeFitting = maxFileSize in 1..FileSystemLimits.HARD_MAX_FILE_SIZE
        if (!isSizeFitting) fail(::maxFileSize, RANGE_MESSAGE, ViolationCodes.INVALID_LIMIT)
        val isCountFitting = maxEntries in 1..FileSystemLimits.HARD_MAX_ENTRIES
        if (!isCountFitting) fail(::maxEntries, RANGE_MESSAGE, ViolationCodes.INVALID_LIMIT)
        val isTimeoutFitting = timeout.isPositive() && timeout <= FileSystemLimits.HARD_TIMEOUT
        if (!isTimeoutFitting) fail(::timeout, RANGE_MESSAGE, ViolationCodes.INVALID_LIMIT)
    }

    /**
     * Compares the mount.
     *
     * @param other the other object.
     * @return `true` if [other] describes the same mount.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is MountModel && facts == other.facts

    /**
     * Hashes the mount.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the mount, escaped.
     *
     * @return the mount as text.
     * @since 1.0.0
     */
    override fun toString(): String = "MountModel(directory=${SafeText.quoted(directory)}, access=$access, " +
        "writers=$writers, maxFileSize=$maxFileSize, maxEntries=$maxEntries, timeout=$timeout, " +
        "isLinkFollowed=$isLinkFollowed, isWatched=$isWatched, isOwnerOnly=$isOwnerOnly)"
}
