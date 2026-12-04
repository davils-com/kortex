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

package com.davils.kortex.core.kontext

import com.davils.kollect.core.health.Impact
import com.davils.kontext.core.Container
import com.davils.kontext.core.Module
import com.davils.kontext.core.Profile
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.core.plugin.Plugin

/**
 * Describes the container of a service: its profile, its modules and the plugins whose instances it holds.
 *
 * ```
 * install(Kontext) {
 *     profile = Profiles.MOCK
 *     modules(payments, orders)
 *     bind(Postgres)
 *     bind(Clients)
 * }
 * ```
 *
 * A bound plugin starts before the container, and its instance is a single of the container, found by its type,
 * such as the `Database` of `Postgres`. A module declares a variant per profile, so that one profile picks the live
 * implementation of a downstream service and another one a mock. Not thread-safe: a builder is filled by one caller
 * and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class KontextBuilder internal constructor() : ValidatingBuilder<KontextConfiguration>() {
    private val modules: MutableList<Module> = mutableListOf()

    private val bindings: MutableList<Binding<*>> = mutableListOf()

    override val subject: String get() = "kontext"

    /**
     * The profile of the container; [Profiles.LIVE] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var profile: Profile = Profiles.LIVE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name of the health indicator of the container: a lower-case letter, then lower-case letters, digits and
     * `_`; `kontext` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_INDICATOR
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far the container pulls the readiness of the service down; [Impact.Critical] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds modules to the container.
     *
     * @param modules the modules.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun modules(vararg modules: Module) {
        checkOpen()
        this.modules += modules
    }

    /**
     * Holds the instance of [plugin] in the container as a single of [I]; the plugin starts before the container,
     * and the service refuses to be described without it.
     *
     * @param I the instance of the plugin.
     * @param plugin the plugin.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public inline fun <reified I : Any> bind(plugin: Plugin<*, *, I>) {
        bound(plugin) { instance -> declare(instance) }
    }

    @PublishedApi
    internal fun <I : Any> bound(plugin: Plugin<*, *, I>, declaration: suspend Container.(I) -> Unit) {
        checkOpen()
        bindings += Binding(plugin, declaration)
    }

    override fun assemble(): KontextConfiguration = KontextConfiguration(
        modules = modules,
        bindings = bindings,
        profile = profile,
        indicator = indicator,
        impact = impact,
    )

    /**
     * The defaults of the plugin.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the health indicator unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INDICATOR: String = "kontext"
    }
}
