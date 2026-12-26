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

package com.davils.kortex.addon.config.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.Config
import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.Opening
import com.davils.konfig.store.OpeningBuilder
import com.davils.konfig.store.configStore
import com.davils.kortex.addon.config.ConfigConfiguration
import com.davils.kortex.addon.config.ConfigDeclaration
import com.davils.kortex.addon.config.OnInvalidText
import com.davils.kortex.core.extension.StartRefusedException

internal class Texts(
    private val settings: ConfigConfiguration,
    private val context: AddonContext,
    private val files: FileSystem,
) {
    private val store: ConfigStore? = settings.mount?.let(::storeOf)

    suspend fun <T> open(declaration: ConfigDeclaration<T>): Config<T> {
        val id = declaration.definition.id
        val opened = store ?: throw StartRefusedException("The configuration $id needs a mount in the section config")
        val opening = opened.open(definition = declaration.definition, defaults = declaration.defaults) {
            describe(declaration)
        }
        return when (opening) {
            is Opening.Opened -> opening.config
            is Opening.Invalid -> refuse(id = id, opening = opening, found = opening.diagnostics)
            is Opening.Corrupt -> refuse(id = id, opening = opening, found = opening.diagnostics)
            is Opening.TooNew, is Opening.Unavailable -> refuse(id = id, opening = opening, found = emptyList())
        }
    }

    suspend fun close() {
        store?.close()
    }

    private fun storeOf(mount: String): ConfigStore {
        val isMounted = files.mount(Scheme.of(mount)) != null
        if (!isMounted) throw StartRefusedException("The section config names the mount $mount, which does not exist")
        return configStore(context.scope) {
            inFiles(
                fileSystem = files,
                root = Path.parse("$mount://"),
                state = Path.parse("$mount://$STATE"),
            )
            environment = settings.environment
            events = context.events
            meters = context.meters
            logger = context.logger
            clock = context.clock
            secrets { settings.resolvers.forEach { resolve -> resolve() } }
        }
    }

    private fun OpeningBuilder.describe(declaration: ConfigDeclaration<*>) {
        scope(ConfigScope.System, "${declaration.definition.id}.yaml")
        if (declaration.isProfiled) settings.profiles.forEach { profile -> profiles(profile) }
        environmentPrefix = declaration.environmentPrefix
        isDegradedAllowed = declaration.onInvalid == OnInvalidText.Defaults
    }

    private fun refuse(id: String, opening: Opening<*>, found: List<ConfigDiagnostic>): Nothing {
        val errors = found.filter { diagnostic -> diagnostic.isError }
        val places = errors.take(MAX_PLACES).map(::placeOf)
        throw StartRefusedException("The configuration $id cannot be opened: $opening $places")
    }

    private fun placeOf(diagnostic: ConfigDiagnostic): String = "${diagnostic.pointer} [${diagnostic.code.value}]"

    private companion object {
        const val STATE: String = ".konfig"
        const val MAX_PLACES: Int = 16
    }
}
