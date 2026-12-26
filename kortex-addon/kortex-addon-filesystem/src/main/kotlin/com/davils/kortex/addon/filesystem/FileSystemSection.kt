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

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "filesystem"

/**
 * The section `filesystem` of the configuration of a service, which configures [FileSystem] from a [FileSystemModel].
 *
 * ```kotlin
 * install(FileSystem, settings[FileSystemSection])
 * ```
 *
 * The directory of the key material that `--secrets` names is kept out of every mount: a mount that holds it, lies in
 * it or reaches it through a link ends the start.
 *
 * @since 1.0.0
 */
public val FileSystemSection: Section<FileSystemModel, FileSystemBuilder> =
    section(configuration<FileSystemModel>(SECTION) { validated() }) { model ->
        val secrets = materials.directory
        configure {
            secrets?.let { directory -> protect(directory) }
            model.mounts.forEach { (name, mount) -> mount(name, mount) }
        }
    }
