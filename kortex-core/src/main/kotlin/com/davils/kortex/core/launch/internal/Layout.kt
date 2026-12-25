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

package com.davils.kortex.core.launch.internal

import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme

internal class Layout(val configs: List<String>, val secrets: String?, val schema: String?) {
    val layers: List<Scheme> get() = configs.indices.map { index -> Scheme.of("$CONFIG$index") }

    companion object {
        const val CONFIG: String = "config-"
        const val FILE: String = "application.yaml"
        val SECRETS: Scheme = Scheme.of("secrets")
        val SCHEMA: Scheme = Scheme.of("schema")
        val STATE: Scheme = Scheme.of("state")
        val SECRETS_ROOT: Path = Path.parse("secrets://")
        val SCHEMA_ROOT: Path = Path.parse("schema://")
        val STATE_ROOT: Path = Path.parse("state://")

        fun fileOf(profile: String): String = "application.$profile.yaml"
    }
}
