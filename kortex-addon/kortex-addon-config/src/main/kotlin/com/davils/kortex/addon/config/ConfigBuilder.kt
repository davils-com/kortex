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
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.store.SecretsBuilder
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.launch.ReloadableSection
import com.davils.kortex.core.launch.Settings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the configuration of a running service.
 *
 * ```kotlin
 * install(Config, settings[ConfigSection]) {
 *     follow(settings)
 *     configuration(LimitsDefinition)
 * }
 * ```
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ConfigBuilder internal constructor() : ValidatingBuilder<ConfigConfiguration>() {
    private val declarations: MutableList<ConfigDeclaration<*>> = mutableListOf()
    private val resolvers: MutableList<SecretsBuilder.() -> Unit> = mutableListOf()
    private val active: MutableList<String> = mutableListOf()
    private var sections: List<ReloadableSection> = emptyList()

    override val subject: String get() = "config"

    /**
     * How often the files are read again, from [MINIMUM_INTERVAL] to [MAXIMUM_INTERVAL]; [DEFAULT_INTERVAL] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var interval: Duration = DEFAULT_INTERVAL
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The mount of the addon `FileSystem` with the configurations of the application, or `null`, the default, when it
     * has none.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var mount: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The environment the overrides of a configuration with an `environmentPrefix` are read from; empty by default, so
     * that no variable changes a service unseen.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var environment: Environment = Environment.EMPTY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Follows the files of the sections that `launch` loaded and takes over its active profiles.
     *
     * A section with a secret that serves only once, such as the join token of `enrollment`, belongs to [except]: the
     * token is replaced or gone soon after the start, which would be reported as a change that waits for a restart or
     * as a file that is not valid any more.
     *
     * @param settings what `launch` handed to the assembly of the service.
     * @param except the sections whose files are read at the start only; none by default.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun follow(settings: Settings, except: Set<Section<*, *>> = emptySet()) {
        checkOpen()
        val ids = except.map { section -> section.id }
        sections = settings.reloads.filter { section -> section.id !in ids }
        active.clear()
        active += settings.profiles
    }

    /**
     * Activates profiles for the configurations of the application, a later one above an earlier one; those of
     * [follow] unless this is called after it.
     *
     * @param names the profiles.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun profiles(vararg names: String) {
        checkOpen()
        active.clear()
        active += names
    }

    /**
     * Declares a configuration of the application, which lies in `<id>.yaml` of [mount].
     *
     * @param T the type of the model.
     * @param definition the definition of konfig, a top-level value, with which the configuration is found again.
     * @param defaults the defaults of the application, or `null` for those of the model.
     * @param block describes how it is opened.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun <T> configuration(
        definition: ConfigDefinition<T>,
        defaults: T? = null,
        block: ConfigDeclarationBuilder<T>.() -> Unit = {},
    ) {
        collect(
            target = declarations,
            builder = ConfigDeclarationBuilder(definition = definition, defaults = defaults),
            property = ConfigConfiguration::declarations,
            block = block,
        )
    }

    /**
     * Adds where the references to secrets are resolved, next to `file`, which [ConfigSection] resolves in the
     * directory `--secrets`. A text never holds a secret itself.
     *
     * @param block the resolvers, as konfig describes them.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun secrets(block: SecretsBuilder.() -> Unit) {
        checkOpen()
        resolvers += block
    }

    override fun assemble(): ConfigConfiguration = ConfigConfiguration(
        interval = interval,
        mount = mount,
        environment = environment,
        profiles = active,
        declarations = declarations,
        sections = sections,
        resolvers = resolvers,
    )

    /**
     * The defaults and limits of the addon.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How often the files are read again unless another interval is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_INTERVAL: Duration = 30.seconds

        /**
         * The shortest interval.
         *
         * @since 1.0.0
         */
        public val MINIMUM_INTERVAL: Duration = 1.seconds

        /**
         * The longest interval.
         *
         * @since 1.0.0
         */
        public val MAXIMUM_INTERVAL: Duration = 1.hours
    }
}
