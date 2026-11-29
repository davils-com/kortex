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

package com.davils.kortex.core

import com.davils.knot.shutdown.Shutdown
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.internal.plugin.Assembled
import com.davils.kortex.core.internal.plugin.Assembly
import com.davils.kortex.core.internal.plugin.Installation
import com.davils.kortex.core.internal.plugin.Problem

/**
 * A service as [ServiceBuilder] describes it: its identity, its telemetry, its shutdown and its plugins in the order
 * they start. Only a description that passed its validation is ever handed out.
 *
 * Immutable and thread-safe.
 *
 * @property telemetry the telemetry.
 * @property shutdown the shutdown of the application, or null when the service creates its own.
 * @since 1.0.0
 */
public class ServiceConfiguration internal constructor(
    private val identity: ServiceIdentity?,
    private val isIdentityDeclared: Boolean,
    public val telemetry: Telemetry,
    public val shutdown: Shutdown?,
    installations: List<Installation<*, *>>,
) : Validatable {
    internal val assembly: Assembly? = identity?.let { found -> Assembly(installations, found) }

    internal val order: List<Assembled<*, *>> = assembly?.order.orEmpty()

    private val plugins: Map<String, List<Problem>> = assembly?.problems.orEmpty()

    /**
     * The identity of the service.
     *
     * @since 1.0.0
     */
    public val serviceIdentity: ServiceIdentity
        get() = checkNotNull(identity) { "Only a valid configuration is handed out" }

    /**
     * The names of the installed plugins, in the order they start.
     *
     * @since 1.0.0
     */
    public val pluginNames: List<String>
        get() = order.map { assembled -> assembled.name }

    override fun ValidationScope.validate() {
        if (!isIdentityDeclared) fail(::identity, "is required", ViolationCodes.MISSING_IDENTITY)
        each(::plugins, plugins) { problems -> problems.forEach { problem -> fail(problem.message, problem.code) } }
    }

    override fun toString(): String {
        val shown: Any = identity ?: MISSING
        return "ServiceConfiguration(identity=$shown, plugins=$pluginNames)"
    }

    private companion object {
        private const val MISSING: String = "missing"
    }
}
