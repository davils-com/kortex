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

import com.davils.knot.environment.Environment
import com.davils.konfig.store.SecretsBuilder
import com.davils.konfig.store.StoreLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.config.internal.INTERVAL_MESSAGE
import com.davils.kortex.addon.config.internal.MOUNT_MESSAGE
import com.davils.kortex.addon.config.internal.isInterval
import com.davils.kortex.addon.config.internal.isMount
import com.davils.kortex.core.launch.ReloadableSection
import kotlin.time.Duration

/**
 * The validated configuration of [Config].
 *
 * Immutable and thread-safe.
 *
 * @property interval how often the files are read again.
 * @property mount the mount with the configurations of the application, or `null` when it has none.
 * @property environment the environment the overrides are read from.
 * @since 1.0.0
 */
public class ConfigConfiguration internal constructor(
    public val interval: Duration,
    public val mount: String?,
    public val environment: Environment,
    profiles: List<String>,
    declarations: List<ConfigDeclaration<*>>,
    sections: List<ReloadableSection>,
    resolvers: List<SecretsBuilder.() -> Unit>,
) : Validatable {
    /**
     * The active profiles, a later one above an earlier one.
     *
     * @since 1.0.0
     */
    public val profiles: List<String> = profiles.immutableList()

    /**
     * The configurations of the application, without those of other addons.
     *
     * @since 1.0.0
     */
    public val declarations: List<ConfigDeclaration<*>> = declarations.immutableList()

    internal val sections: List<ReloadableSection> = sections.immutableList()

    internal val resolvers: List<SecretsBuilder.() -> Unit> = resolvers.immutableList()

    override fun ValidationScope.validate() {
        if (!isInterval(interval)) fail(::interval, INTERVAL_MESSAGE, ViolationCodes.INVALID_INTERVAL)
        val isPlaced = declarations.isEmpty() || mount != null
        if (!isPlaced) fail(::mount, "must name the mount of the configurations", ViolationCodes.INVALID_MOUNT)
        if (!isMount(mount)) fail(::mount, MOUNT_MESSAGE, ViolationCodes.INVALID_MOUNT)
        val ids = declarations.map { declaration -> declaration.definition.id }
        val isUnique = ids.distinct().size == ids.size
        if (!isUnique) fail(::declarations, "must declare every id once", ViolationCodes.DUPLICATE)
        if (ids.size > StoreLimits.MAX_OPEN) fail(::declarations, TOO_MANY, ViolationCodes.TOO_MANY)
        if (profiles.size > StoreLimits.MAX_PROFILES) fail(::profiles, TOO_MANY, ViolationCodes.TOO_MANY)
    }

    override fun toString(): String {
        val ids = declarations.map { declaration -> declaration.definition.id }
        val followed = sections.map(ReloadableSection::id)
        return "ConfigConfiguration(interval=$interval, mount=${mount ?: "none"}, profiles=$profiles, " +
            "configurations=$ids, sections=$followed)"
    }

    private companion object {
        const val TOO_MANY: String = "holds more than konfig allows"
    }
}
