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
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.violation.ViolationPath
import com.davils.kortex.core.internal.plugin.Installation
import com.davils.kortex.core.plugin.Plugin

/**
 * Describes a service: its identity, its telemetry, its shutdown and the plugins installed in it.
 *
 * ```
 * val orders = service(scope = scope, dispatcher = Dispatchers.IO) {
 *     identity {
 *         name = "orders"
 *         version = "1.4.0"
 *     }
 *     install(Greeter) { greeting = "Hello" }
 * }
 * ```
 *
 * Every problem of the description, of the configurations of the plugins and of the dependencies between them is
 * reported at once, under the path of its property, such as `identity.name` or `plugins["greeter"].greeting`. Not
 * thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ServiceBuilder internal constructor(private val instance: UuidV7) :
    ValidatingBuilder<ServiceConfiguration>() {
    private var identity: ServiceIdentity? = null
    private var isIdentityDeclared: Boolean = false
    private var telemetry: Telemetry? = null
    private val plugins: MutableList<Installation<*, *>> = mutableListOf()

    override val subject: String get() = "service"

    /**
     * The coordinated shutdown of the application, such as one installed for the process with `Shutdown.install` of
     * Knot; when it is null, the service creates a shutdown of its own in its scope. The service never installs a
     * process hook.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var shutdown: Shutdown? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the identity of the service; required, once.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun identity(block: ServiceIdentityBuilder.() -> Unit) {
        isIdentityDeclared = true
        identity = nested(ServiceIdentityBuilder(instance), ::identity, block)
    }

    /**
     * Describes the telemetry of the service; optional, at most once.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun telemetry(block: TelemetryBuilder.() -> Unit) {
        telemetry = nested(TelemetryBuilder(), ::telemetry, block)
    }

    /**
     * Installs [plugin] with the configuration [configure] describes. Its problems are reported under
     * `plugins["<name of the plugin>"]`; a plugin with an invalid configuration is left out of the service.
     *
     * @param B the builder of the configuration.
     * @param C the validated configuration.
     * @param I the instance the plugin provides.
     * @param plugin the plugin.
     * @param configure the configuration.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun <B : ValidatingBuilder<C>, C : Validatable, I : Any> install(
        plugin: Plugin<B, C, I>,
        configure: B.() -> Unit = {},
    ) {
        checkOpen()
        val builder = plugin.configuration()
        builder.configure()
        val report = builder.validate()
        adopt(report.violations, ViolationPath.named(::plugins).key(plugin.name))
        if (!report.isValid) return
        plugins += Installation(plugin, builder.build())
    }

    override fun assemble(): ServiceConfiguration = ServiceConfiguration(
        identity = identity,
        isIdentityDeclared = isIdentityDeclared,
        telemetry = telemetry ?: TelemetryBuilder().build(),
        shutdown = shutdown,
        installations = plugins.toList(),
    )
}
