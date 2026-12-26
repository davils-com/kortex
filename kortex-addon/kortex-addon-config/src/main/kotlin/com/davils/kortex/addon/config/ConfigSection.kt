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

package com.davils.kortex.addon.config

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.addon.config.internal.MaterialSecrets
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "config"

/**
 * The section `config` of the configuration of a service, which configures [Config] from a [ConfigModel].
 *
 * ```kotlin
 * install(Config, settings[ConfigSection]) { follow(settings) }
 * ```
 *
 * A configuration of the application names a secret of the directory `--secrets` as `${'$'}{file:orders/password}`; a
 * file that others than its owner may read is refused.
 *
 * @since 1.0.0
 */
public val ConfigSection: Section<ConfigModel, ConfigBuilder> =
    section(configuration<ConfigModel>(SECTION) { validated() }) { model ->
        val files = MaterialSecrets(materials)
        configure {
            interval = model.interval
            mount = model.mount
            secrets { resolver(files) }
        }
    }
