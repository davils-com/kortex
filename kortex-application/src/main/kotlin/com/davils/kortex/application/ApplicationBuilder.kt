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

package com.davils.kortex.application

import com.davils.knot.configuration.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.configuration.Section
import com.davils.kortex.core.ServiceBuilder
import com.davils.krypt.primitive.Crypto

/**
 * Declares an application: its name and version, the sections of its configuration, the resolvers of its secrets and
 * the assembly of its service from the configuration it loaded.
 *
 * Not thread-safe; used by one coroutine while [application] runs its block.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ApplicationBuilder internal constructor() : ValidatingBuilder<ApplicationConfiguration>() {
    private val sections: MutableList<Section<*, *>> = mutableListOf()
    private val resolvers: MutableList<SecretResolver> = mutableListOf()
    private var assembly: (ServiceBuilder.(Settings) -> Unit)? = null

    override val subject: String get() = "application"

    /**
     * The lower-case kebab name of the application, such as `orders`, shown by `--version` and naming its catalog of
     * schemas; required.
     *
     * @since 1.0.0
     */
    public var name: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The version of the application, shown by `--version`; required.
     *
     * @since 1.0.0
     */
    public var version: String = ""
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
     * Whether the shutdown of the service is installed in the process, with the hook that runs it when the process
     * is asked to end; `true` by default. A test turns it off.
     *
     * @since 1.0.0
     */
    public var isProcessHooked: Boolean = true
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
     * @param resolver the resolver; foreign code, whose failures Knot contains.
     * @since 1.0.0
     */
    public fun secrets(resolver: SecretResolver) {
        checkOpen()
        resolvers += resolver
    }

    /**
     * Assembles the service from the configuration the application loaded; [block] runs once, after every section was
     * read, validated and prepared.
     *
     * @param block assembles the service.
     * @since 1.0.0
     */
    public fun service(block: ServiceBuilder.(Settings) -> Unit) {
        checkOpen()
        assembly = block
    }

    override fun assemble(): ApplicationConfiguration = ApplicationConfiguration(
        name = name,
        version = version,
        crypto = crypto,
        isProcessHooked = isProcessHooked,
        sections = sections,
        resolvers = resolvers,
        assembly = assembly,
    )
}
