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

package com.davils.kortex.addon.filesystem

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.katalog.core.FileSystemBuilder as KatalogBuilder

/**
 * The validated configuration of [FileSystem].
 *
 * Immutable and thread-safe.
 *
 * @property indicator the name of the health indicator.
 * @property impact how far a mount that cannot be reached pulls the readiness of the service down.
 * @since 1.0.0
 */
public class FileSystemConfiguration internal constructor(
    mountsByName: Map<String, MountModel>,
    blocks: List<KatalogBuilder.() -> Unit>,
    guarded: List<String>,
    public val indicator: String,
    public val impact: Impact,
) : Validatable {
    internal val refinements: List<KatalogBuilder.() -> Unit> = blocks.immutableList()

    internal val protected: List<String> = guarded.immutableList()

    /**
     * The mounts by their name, without those of [FileSystemBuilder.katalog].
     *
     * @since 1.0.0
     */
    public val mounts: Map<String, MountModel> = mountsByName.immutableMap()

    override fun ValidationScope.validate() {
        with(FileSystemModel(mounts)) { validate() }
        if (names.matches(indicator)) return
        fail(::indicator, NAME_MESSAGE, ViolationCodes.INVALID_NAME)
    }

    override fun toString(): String =
        "FileSystemConfiguration(mounts=${mounts.keys}, indicator=$indicator, impact=$impact)"

    private companion object {
        private const val NAME_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits and _"
        private val names: Regex = Regex("[a-z][a-z0-9_]{0,62}")
    }
}
