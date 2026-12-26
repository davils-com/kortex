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

package com.davils.kortex.addon.filesystem

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.katalog.core.FileSystemBuilder as KatalogBuilder

/**
 * Describes the file system of a service.
 *
 * ```kotlin
 * install(FileSystem, settings[FileSystemSection]) {
 *     mount("exports", MountModel("/var/lib/orders/exports", access = MountAccess.ReadWrite))
 *     katalog { mount(Scheme.of("scratch")) { memory() } }
 * }
 * ```
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class FileSystemBuilder internal constructor() : ValidatingBuilder<FileSystemConfiguration>() {
    private val mounts: MutableMap<String, MountModel> = linkedMapOf()
    private val blocks: MutableList<KatalogBuilder.() -> Unit> = mutableListOf()
    private val guarded: MutableList<String> = mutableListOf()

    override val subject: String get() = "file system"

    /**
     * The name of the health indicator: a lower-case letter, then lower-case letters, digits and `_`; `filesystem` by
     * default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var indicator: String = DEFAULT_INDICATOR
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How far a mount that cannot be reached pulls the readiness of the service down; [Impact.Critical] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Mounts a directory under [name]; a mount of the same name, such as one of the section, is replaced.
     *
     * @param name the name, which is the scheme of the paths of the mount.
     * @param mount the directory and what the service may do there.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun mount(name: String, mount: MountModel) {
        checkOpen()
        mounts[name] = mount
    }

    /**
     * Refines the file system with the DSL of katalog, such as mounts in memory, archives, access rules by role,
     * further limits and ignore rules. It runs when the addon starts, after the mounts of [mount], whose problems then
     * fail the start.
     *
     * A local directory mounted here is checked like one of [mount]: only its owner may write to it, links must not
     * leave it and it must not reach the key material of the service.
     *
     * @param configure the refinement.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun katalog(configure: KatalogBuilder.() -> Unit) {
        checkOpen()
        blocks += configure
    }

    internal fun protect(directory: String) {
        checkOpen()
        guarded += directory
    }

    override fun assemble(): FileSystemConfiguration = FileSystemConfiguration(
        mountsByName = mounts,
        blocks = blocks,
        guarded = guarded,
        indicator = indicator,
        impact = impact,
    )

    /**
     * The defaults of the addon.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the health indicator unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INDICATOR: String = "filesystem"
    }
}
