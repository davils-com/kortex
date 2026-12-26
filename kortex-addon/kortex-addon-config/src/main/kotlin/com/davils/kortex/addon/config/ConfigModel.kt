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

package com.davils.kortex.addon.config

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.config.internal.INTERVAL_MESSAGE
import com.davils.kortex.addon.config.internal.MOUNT_MESSAGE
import com.davils.kortex.addon.config.internal.isInterval
import com.davils.kortex.addon.config.internal.isMount
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The section `config` of the configuration of a service, turned into the configuration of [Config] by
 * [ConfigSection].
 *
 * ```yaml
 * config:
 *   interval: 30s
 *   mount: settings
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property interval how often the files are read again, from 1 second to 1 hour; 30 seconds by default.
 * @property mount the mount of the addon `FileSystem` with the configurations of the application, or `null` when it has
 * none.
 * @since 1.0.0
 */
@Serializable
public class ConfigModel(
    @Serializable(with = DurationText::class)
    public val interval: Duration = ConfigBuilder.DEFAULT_INTERVAL,
    public val mount: String? = null,
) : Validatable {
    /**
     * Requires an interval in range and a name a mount can have.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isInterval(interval)) fail(::interval, INTERVAL_MESSAGE, ViolationCodes.INVALID_INTERVAL)
        if (!isMount(mount)) fail(::mount, MOUNT_MESSAGE, ViolationCodes.INVALID_MOUNT)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean =
        other is ConfigModel && interval == other.interval && mount == other.mount

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = listOf(interval, mount).hashCode()

    /**
     * Shows the section, escaped.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String = "ConfigModel(interval=$interval, mount=${SafeText.quoted(mount ?: "none")})"
}
