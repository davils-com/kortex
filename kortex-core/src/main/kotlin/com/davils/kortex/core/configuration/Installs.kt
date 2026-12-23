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

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.Addon
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.Validatable

/**
 * Installs [addon] with the configuration its section prepared, refined by [configure].
 *
 * The section sets the builder first; what [configure] sets overrides it, so code always wins over a file. The
 * problems of the configuration are reported like those of [HostBuilder.install].
 *
 * @param B the builder of the configuration.
 * @param C the validated configuration.
 * @param I the instance the addon provides.
 * @param addon the addon.
 * @param configured the configuration prepared from the section of the addon.
 * @param configure refines the configuration.
 * @throws IllegalStateException when the builder was already evaluated.
 * @since 1.0.0
 */
public fun <B : ValidatingBuilder<C>, C : Validatable, I : Any> HostBuilder.install(
    addon: Addon<B, C, I>,
    configured: Configured<B>,
    configure: B.() -> Unit = {},
) {
    install(addon) {
        configured.applyTo(this)
        configure()
    }
}
