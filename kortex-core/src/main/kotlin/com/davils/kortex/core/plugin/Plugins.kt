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
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.validation.Validatable
import com.davils.kortex.core.Limits

private val pluginNames: NameRule = nameRule {
    isStrict = true
    maxLength = Limits.MAX_PLUGIN_NAME_LENGTH
    example = "health"
}

/**
 * Creates a plugin with a configuration, in the manner of `createApplicationPlugin` of Ktor.
 *
 * ```
 * val Greeter = createPlugin(name = "greeter", configuration = ::GreeterBuilder) {
 *     val server = requires(Server)
 *     start { Greeter(configuration.greeting, server.get()) }
 * }
 * ```
 *
 * [configuration] is called once for every installation, so that every installation gets a builder of its own.
 *
 * @param B the builder of the configuration.
 * @param C the validated configuration.
 * @param I the instance the plugin provides.
 * @param name the name of the plugin: lower-case letters, digits and single dashes, starting with a letter,
 *   at most [Limits.MAX_PLUGIN_NAME_LENGTH] characters, such as `health` or `control-plane`.
 * @param configuration creates a new builder of the configuration.
 * @param setup declares what the plugin needs, contributes and does.
 * @return the plugin.
 * @throws IllegalArgumentException when [name] is not such a name.
 * @since 1.0.0
 */
public fun <B : ValidatingBuilder<C>, C : Validatable, I : Any> createPlugin(
    name: String,
    configuration: () -> B,
    setup: PluginSetup<C, I>.() -> Unit,
): Plugin<B, C, I> {
    require(pluginNames.matches(name)) { "A plugin name must be like ${pluginNames.example}" }
    return Plugin(name = name, configuration = configuration, setup = setup)
}

/**
 * Creates a plugin without a configuration.
 *
 * @param I the instance the plugin provides.
 * @param name the name of the plugin, as for the plugin with a configuration.
 * @param setup declares what the plugin needs, contributes and does.
 * @return the plugin.
 * @throws IllegalArgumentException when [name] is not a valid name of a plugin.
 * @since 1.0.0
 */
public fun <I : Any> createPlugin(
    name: String,
    setup: PluginSetup<Unconfigured, I>.() -> Unit,
): Plugin<UnconfiguredBuilder, Unconfigured, I> = createPlugin(
    name = name,
    configuration = ::UnconfiguredBuilder,
    setup = setup,
)
