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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.core.addon.AddonSetup
import com.davils.kaddon.core.addon.Dependency
import com.davils.kontext.core.Container
import com.davils.kontext.core.Module
import com.davils.kontext.core.Profile
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes the container of the addon [Kontext]: its profile, its modules and the addons whose instances it holds.
 *
 * Not thread-safe: a builder is used only while its block runs.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class KontextBuilder internal constructor() : ValidatingBuilder<KontextConfiguration>() {
    private val modules: MutableList<Module> = mutableListOf()

    private val bindings: MutableList<Binding<*>> = mutableListOf()

    override val subject: String get() = "kontext"

    /**
     * The profile of the container, which picks between the live and the mock variants of a module;
     * [Profiles.LIVE] by default.
     *
     * @since 1.0.0
     */
    public var profile: Profile = Profiles.LIVE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds [modules] to the container.
     *
     * @param modules the modules.
     * @since 1.0.0
     */
    public fun modules(vararg modules: Module) {
        checkOpen()
        this.modules += modules
    }

    /**
     * Binds the instance of [addon] into the container: [Kontext] requires [addon], so it starts after it, the host
     * refuses to be described without it, and unloading [addon] unloads or refuses [Kontext] first. Once [addon]
     * started, [declaration] runs with its instance; by default it declares the instance as a single of type [I].
     * Every addon is bound once.
     *
     * @param I the instance of the addon.
     * @param addon the addon.
     * @param declaration declares what the container offers of the instance.
     * @since 1.0.0
     */
    public inline fun <reified I : Any> bind(
        addon: Addon<*, *, I>,
        noinline declaration: suspend Container.(instance: I) -> Unit = { instance -> val _ = declare(instance) },
    ) {
        bound(id = addon.id, dependency = { requires(addon) }, declaration = declaration)
    }

    /**
     * Binds the instance of the addon [id] into the container, for an addon whose value is not shared, such as one
     * loaded from an archive. [Kontext] requires it as the other [bind] does; its instance is checked against [I]
     * when [Kontext] starts, and the start fails when it is of another class. Every addon is bound once.
     *
     * @param I the class the instance of the addon must be of.
     * @param id the id of the addon.
     * @param declaration declares what the container offers of the instance; by default the instance as a single
     *   of type [I].
     * @since 1.0.0
     */
    public inline fun <reified I : Any> bind(
        id: AddonId,
        noinline declaration: suspend Container.(instance: I) -> Unit = { instance -> val _ = declare(instance) },
    ) {
        bound(id = id, dependency = { requires(id, I::class) }, declaration = declaration)
    }

    @PublishedApi
    internal fun <I : Any> bound(
        id: AddonId,
        dependency: AddonSetup<*, *>.() -> Dependency<I>,
        declaration: suspend Container.(I) -> Unit,
    ) {
        checkOpen()
        bindings += Binding(id = id, dependency = dependency, declaration = declaration)
    }

    override fun assemble(): KontextConfiguration = KontextConfiguration(
        modules = modules,
        bindings = bindings,
        profile = profile,
    )
}
