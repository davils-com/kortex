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

package com.davils.kortex.core.launch

import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.configuration.Section
import com.davils.krypt.primitive.Crypto

/**
 * Declares an application: its name and version, the sections of its configuration, the resolvers of its secrets and
 * the assembly of its service from the configuration it loaded.
 *
 * Not thread-safe; used by one coroutine while [launch] runs its block.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class LaunchBuilder internal constructor() : ValidatingBuilder<LaunchConfiguration>() {
    private val sections: MutableList<Section<*, *>> = mutableListOf()
    private val resolvers: MutableList<SecretResolver> = mutableListOf()
    private var assembly: (suspend ServiceBuilder.(Settings) -> Unit)? = null

    override val subject: String get() = "application"

    /**
     * The lower-case kebab name of the application, such as `orders`: the name of its service, shown by `--version`
     * and naming its catalog of schemas; required.
     *
     * @since 1.0.0
     */
    public var name: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The version of the application, also of its service, shown by `--version`; required.
     *
     * @since 1.0.0
     */
    public var version: SemanticVersion? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The primitives that decode key material and back the TLS contexts built from it.
     *
     * @since 1.0.0
     */
    public var crypto: Crypto = Crypto()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Adds [sections] to the configuration of the application; each is read from the key of its id in
     * `application.yaml`, such as `etcd`.
     *
     * @param sections the sections, each with an id of its own.
     * @since 1.0.0
     */
    public fun sections(vararg sections: Section<*, *>) {
        checkOpen()
        this.sections += sections
    }

    /**
     * Adds [resolver] for the references of secrets of its scheme, such as a vault. The schemes `env` and `file`
     * belong to the application.
     *
     * @param resolver the resolver; foreign code, whose failures Konfig contains.
     * @since 1.0.0
     */
    public fun secrets(resolver: SecretResolver) {
        checkOpen()
        resolvers += resolver
    }

    /**
     * Describes the service from the configuration the application loaded, as [com.davils.kortex.core.kortex] does;
     * [block] runs once, after every section was read, validated and prepared. The identity of the service is the
     * [name] and the [version] of the application, so [block] declares none.
     *
     * [block] may suspend, such as to enroll with the authority of a mesh before it describes the addons that need the
     * certificate; it never runs for `--check` or any other option that only shows something. What it throws ends the
     * application with [LaunchExit.CONFIGURATION] before anything started.
     *
     * @param block describes the service.
     * @since 1.0.0
     */
    public fun kortex(block: suspend ServiceBuilder.(Settings) -> Unit) {
        checkOpen()
        assembly = block
    }

    override fun assemble(): LaunchConfiguration = LaunchConfiguration(
        name = name,
        declared = version,
        crypto = crypto,
        sections = sections,
        resolvers = resolvers,
        assembly = assembly,
    )
}
