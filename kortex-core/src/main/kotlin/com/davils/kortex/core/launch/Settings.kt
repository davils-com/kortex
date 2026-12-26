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

package com.davils.kortex.core.launch

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.Section

/**
 * The configuration an application loaded, handed to the assembly of its service: the configuration of every
 * section, prepared with its key material, the active profiles and the fingerprint of the effective configuration.
 *
 * ```kotlin
 * kortex { settings ->
 *     kaddon { install(Etcd, settings[EtcdSection]) }
 * }
 * ```
 *
 * Immutable and thread-safe.
 *
 * @param profiles the active profiles, in the order of the command line.
 * @property fingerprint the SHA-256 of the effective configuration of every section with its secrets masked, as
 * `sha256:` and lower-case hex, the same on every instance that runs the same configuration.
 * @property materials loads the key material of the application, for what a section does not cover.
 * @param configured the configuration of every section of the application.
 * @param reloads the sections that can be read again.
 * @since 1.0.0
 */
public class Settings internal constructor(
    profiles: List<String>,
    public val fingerprint: String,
    public val materials: Materials,
    private val configured: Map<Section<*, *>, Configured<*>>,
    reloads: List<ReloadableSection> = emptyList(),
) {
    /**
     * The sections of the application that can be read again while the service runs, for the addon `Config`.
     *
     * @since 1.0.0
     */
    @DavilsInternal
    public val reloads: List<ReloadableSection> = reloads.immutableList()

    /**
     * The active profiles, in the order of the command line.
     *
     * @since 1.0.0
     */
    public val profiles: List<String> = profiles.immutableList()

    /**
     * Whether the profile [ProfileNames.PRODUCTION] is active.
     *
     * @since 1.0.0
     */
    public val isProduction: Boolean get() = ProfileNames.PRODUCTION in profiles

    /**
     * Whether the profile [ProfileNames.MOCK] is active, never together with [isProduction].
     *
     * @since 1.0.0
     */
    public val isMock: Boolean get() = ProfileNames.MOCK in profiles

    /**
     * The configuration [section] prepared, to be installed with its addon; what the caller of `install` sets
     * afterwards overrides it.
     *
     * @param B the builder of the configuration of the addon.
     * @param section a section the application declared.
     * @return the configuration of the addon.
     * @throws IllegalArgumentException if the application did not declare [section].
     * @since 1.0.0
     */
    public operator fun <B> get(section: Section<*, B>): Configured<B> {
        val found = requireNotNull(configured[section]) { "The application declares no section ${section.id}" }
        @Suppress("UNCHECKED_CAST")
        return found as Configured<B>
    }

    /**
     * Shows the profiles, the fingerprint and the sections, never a value.
     *
     * @return the settings as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val sections = configured.keys.map(Section<*, *>::id)
        return "Settings(profiles=$profiles, fingerprint=$fingerprint, sections=$sections)"
    }
}
