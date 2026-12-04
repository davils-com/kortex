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

package com.davils.kortex.core.configuration

import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.Validatable
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.plugin.Plugin

/**
 * Installs [plugin] with the configuration its section prepared, refined by [configure].
 *
 * The section sets the builder first; what [configure] sets overrides it, so code always wins over a file. The
 * problems of the configuration are reported like those of [ServiceBuilder.install].
 *
 * @param B the builder of the configuration.
 * @param C the validated configuration.
 * @param I the instance the plugin provides.
 * @param plugin the plugin.
 * @param configured the configuration prepared from the section of the plugin.
 * @param configure refines the configuration.
 * @throws IllegalStateException when the builder was already evaluated.
 * @since 1.0.0
 */
public fun <B : ValidatingBuilder<C>, C : Validatable, I : Any> ServiceBuilder.install(
    plugin: Plugin<B, C, I>,
    configured: Configured<B>,
    configure: B.() -> Unit = {},
) {
    install(plugin) {
        configured.applyTo(this)
        configure()
    }
}
