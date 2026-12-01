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

package com.davils.kortex.application

import com.davils.knot.configuration.core.secret.ENVIRONMENT_SCHEME
import com.davils.knot.configuration.core.secret.SecretResolver
import com.davils.knot.configuration.store.FILE_SCHEME
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.configuration.Section
import com.davils.kortex.core.ServiceBuilder
import com.davils.krypt.primitive.Crypto

private const val MAXIMUM_NAME: Int = 63

private val reservedSchemes: Set<String> = setOf(ENVIRONMENT_SCHEME, FILE_SCHEME)

/**
 * The validated declaration of an application, built by [ApplicationBuilder].
 *
 * Immutable and thread-safe.
 *
 * @property name the lower-case kebab name of the application.
 * @property version the version of the application.
 * @property crypto the primitives of the key material.
 * @property isProcessHooked whether the shutdown is installed in the process.
 * @param sections the sections of the configuration.
 * @param resolvers the resolvers of secrets of the application.
 * @param assembly assembles the service, or `null` when none was declared, which is refused.
 * @since 1.0.0
 */
public class ApplicationConfiguration internal constructor(
    public val name: String,
    public val version: String,
    public val crypto: Crypto,
    public val isProcessHooked: Boolean,
    sections: List<Section<*, *>>,
    resolvers: List<SecretResolver>,
    private val assembly: (ServiceBuilder.(Settings) -> Unit)?,
) : Validatable {
    /**
     * The sections of the configuration, in their order.
     *
     * @since 1.0.0
     */
    public val sections: List<Section<*, *>> = sections.immutableList()

    /**
     * The resolvers of secrets of the application, after those of `env` and `file`.
     *
     * @since 1.0.0
     */
    public val resolvers: List<SecretResolver> = resolvers.immutableList()

    internal val service: ServiceBuilder.(Settings) -> Unit = assembly ?: {}

    /**
     * Requires a kebab name, a version, sections and schemes of their own and a service.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (!isKebab(name)) fail(::name, "must be a lower-case kebab name such as orders", ViolationCodes.INVALID_NAME)
        if (version.isBlank()) fail(::version, "must not be blank", ViolationCodes.MISSING_VERSION)
        val ids = sections.map(Section<*, *>::id)
        if (ids.distinct().size != ids.size) {
            fail(::sections, "must each have an id of their own", ViolationCodes.DUPLICATE_SECTION)
        }
        val schemes = resolvers.map(SecretResolver::scheme)
        val isOwn = schemes.distinct().size == schemes.size && schemes.none { scheme -> scheme in reservedSchemes }
        if (!isOwn) {
            fail(
                ::resolvers,
                "must each have a scheme of their own other than env and file",
                ViolationCodes.DUPLICATE_SCHEME,
            )
        }
        if (assembly == null) fail(::service, "must be assembled with service { }", ViolationCodes.MISSING_SERVICE)
    }

    /**
     * Shows the name, the version and the sections.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ApplicationConfiguration(name=$name, version=$version, sections=${sections.map(Section<*, *>::id)}, " +
            "resolvers=${resolvers.size}, isProcessHooked=$isProcessHooked)"
}

internal fun isKebab(text: String): Boolean {
    val words = text.split('-')
    val isShaped = text.length in 1..MAXIMUM_NAME && text.first().isLowerCase()
    return isShaped && words.all { word -> word.isNotEmpty() && word.all { character -> isKebabCharacter(character) } }
}

private fun isKebabCharacter(character: Char): Boolean = character in 'a'..'z' || character in '0'..'9'
