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

package com.davils.kortex.core.plugin

import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.Validatable

/**
 * A plugin of a service, in the manner of a plugin of Ktor: a name, a validated configuration and a setup that
 * declares what the plugin needs and provides, made with [createPlugin] and installed with
 * [com.davils.kortex.core.ServiceBuilder.install].
 *
 * A plugin is also the key under which its instance is found: other plugins name it in
 * [PluginSetup.requires] and [PluginSetup.optional], and a running service hands its instance out through
 * [com.davils.kortex.core.Service.plugin]. Two plugins are the same only when they are the same object, so a plugin is
 * declared once, as a top-level value.
 *
 * Immutable and thread-safe.
 *
 * @param B the builder of the configuration.
 * @param C the validated configuration.
 * @param I the instance the plugin provides once it started.
 * @property name the name of the plugin, unique within a service.
 * @param configuration creates a new builder of the configuration for every installation.
 * @param setup declares what the plugin needs, contributes and does.
 * @since 1.0.0
 */
public class Plugin<B : ValidatingBuilder<C>, C : Validatable, I : Any> internal constructor(
    public val name: String,
    internal val configuration: () -> B,
    internal val setup: PluginSetup<C, I>.() -> Unit,
) {
    override fun toString(): String = "Plugin($name)"
}
