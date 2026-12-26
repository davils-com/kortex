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

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * A configuration of the application with how the addon [Config] opens it, made with [configurationOf] or
 * [ConfigBuilder.configuration].
 *
 * Immutable and thread-safe.
 *
 * @param T the type of the model.
 * @property definition the definition of konfig.
 * @param defaults the defaults of the application, or `null` for those of the model.
 * @property environmentPrefix the prefix of the environment variables that override a value, or `null` for none.
 * @property isProfiled whether the active profiles apply to it.
 * @property onInvalid what happens when its text is not valid when the service starts.
 * @since 1.0.0
 */
public class ConfigDeclaration<T> internal constructor(
    public val definition: ConfigDefinition<T>,
    internal val defaults: T?,
    public val environmentPrefix: String?,
    public val isProfiled: Boolean,
    public val onInvalid: OnInvalidText,
) : Validatable {
    /**
     * Requires an upper snake case prefix and a definition that refuses secrets in plain text.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val prefix = environmentPrefix
        val isPrefixValid = prefix == null || ConfigLayers.isValidPrefix(prefix)
        if (!isPrefixValid) fail(::environmentPrefix, "must be upper snake case", ViolationCodes.INVALID_PREFIX)
        val isSafe = !definition.containsSecrets() || definition.policies.onPlaintextSecret == OnPlaintextSecret.Refuse
        if (!isSafe) {
            fail(::definition, "must refuse secrets in plain text in its policies", ViolationCodes.PLAINTEXT_SECRETS)
        }
    }

    /**
     * Shows the id of the definition and the options, never a value.
     *
     * @return the declaration as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ConfigDeclaration(${definition.id}, isProfiled=$isProfiled, onInvalid=$onInvalid)"
}

/**
 * Declares a configuration for [Configurations].
 *
 * @param T the type of the model.
 * @param definition the definition of konfig, a top-level value.
 * @param defaults the defaults of the application, or `null` for those of the model.
 * @param block describes how it is opened.
 * @return the declaration.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
 * @since 1.0.0
 */
public fun <T> configurationOf(
    definition: ConfigDefinition<T>,
    defaults: T? = null,
    block: ConfigDeclarationBuilder<T>.() -> Unit = {},
): ConfigDeclaration<T> {
    val builder = ConfigDeclarationBuilder(definition = definition, defaults = defaults)
    builder.block()
    return builder.build()
}
