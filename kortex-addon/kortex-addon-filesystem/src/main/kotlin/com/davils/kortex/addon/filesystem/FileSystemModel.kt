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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * The section `filesystem` of the configuration of a service: the directories it reaches by name, turned into the
 * configuration of [FileSystem] by [FileSystemSection].
 *
 * ```yaml
 * filesystem:
 *   mounts:
 *     migrations:
 *       directory: /etc/orders/migrations
 *     exports:
 *       directory: /var/lib/orders/exports
 *       access: ReadWrite
 *       maxFileSize: 16777216
 * ```
 *
 * Immutable and thread-safe.
 *
 * @param mountsByName the mounts by their name, written as `mounts`.
 * @since 1.0.0
 */
@Serializable
public class FileSystemModel(
    @SerialName("mounts")
    private val mountsByName: Map<String, MountModel> = emptyMap(),
) : Validatable {
    /**
     * The mounts by their name.
     *
     * @since 1.0.0
     */
    @Transient
    public val mounts: Map<String, MountModel> = mountsByName.immutableMap()

    /**
     * Requires a name every path can start with for each mount, and every mount to be valid.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val refused = mounts.keys.filterNot(::isMountName)
        if (refused.isNotEmpty()) fail(::mounts, MOUNT_MESSAGE, ViolationCodes.INVALID_MOUNT)
        within(::mounts) { mounts.values.forEach { mount -> with(mount) { validate() } } }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is FileSystemModel && mountsByName == other.mountsByName

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = mountsByName.hashCode()

    /**
     * Shows the section, escaped.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shown = mounts.entries.joinToString(prefix = "{", postfix = "}") { (name, mount) ->
            "${SafeText.quoted(name)}=$mount"
        }
        return "FileSystemModel(mounts=$shown)"
    }
}
