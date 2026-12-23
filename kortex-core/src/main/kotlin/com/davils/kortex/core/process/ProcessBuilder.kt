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

package com.davils.kortex.core.process

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes the tie of the addon [Process]. Without a block the defaults of the platform apply; on the JVM `jvm { }`
 * tunes them.
 *
 * Not thread-safe: a builder is used only while its block runs.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ProcessBuilder internal constructor() : ValidatingBuilder<ProcessConfiguration>() {
    private val providers: MutableList<ProcessProvider> = mutableListOf()

    override val subject: String get() = "process"

    internal fun bindTo(provider: ProcessProvider) {
        checkOpen()
        providers += provider
    }

    override fun assemble(): ProcessConfiguration = ProcessConfiguration(providers)
}
