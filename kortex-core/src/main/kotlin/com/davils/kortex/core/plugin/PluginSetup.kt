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

package com.davils.kortex.core.plugin

import com.davils.knot.shutdown.ShutdownPlanBuilder
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.validation.Validatable
import com.davils.kortex.core.ServiceIdentity

/**
 * The setup of a plugin: what it needs, what it contributes and how it starts and stops. The setup runs once, when
 * the service is described, before anything starts; it only declares and never does work.
 *
 * Every problem the setups of a service reveal, a missing dependency, a cycle, a missing or a second [start], is
 * reported at once by [com.davils.kortex.core.service]. Not thread-safe: a setup is used only while it runs.
 *
 * @param C the validated configuration of the plugin.
 * @param I the instance the plugin provides.
 * @since 1.0.0
 */
@DavilsDsl
public interface PluginSetup<C : Validatable, I : Any> {
    /**
     * The configuration the plugin was installed with, already validated.
     *
     * @since 1.0.0
     */
    public val configuration: C

    /**
     * The identity of the service the plugin is installed in.
     *
     * @since 1.0.0
     */
    public val identity: ServiceIdentity

    /**
     * Declares that this plugin needs [plugin]: it starts after it, and the service refuses to be described without it.
     *
     * @param D the instance of the needed plugin.
     * @param plugin the needed plugin.
     * @return its instance, available from [start] on.
     * @since 1.0.0
     */
    public fun <D : Any> requires(plugin: Plugin<*, *, D>): Dependency<D>

    /**
     * Declares that this plugin uses [plugin] when it is installed: it then starts after it.
     *
     * @param D the instance of the used plugin.
     * @param plugin the used plugin.
     * @return its instance, available from [start] on, or null when the plugin is not installed.
     * @since 1.0.0
     */
    public fun <D : Any> optional(plugin: Plugin<*, *, D>): Dependency<D?>

    /**
     * Contributes [contribution] under [key], such as a route or a health indicator, for every plugin that collects
     * [key]. A contribution creates no order between plugins.
     *
     * @param T the type of the contributions.
     * @param key the key.
     * @param contribution the contribution.
     * @since 1.0.0
     */
    public fun <T : Any> contribute(key: ContributionKey<T>, contribution: T)

    /**
     * Collects everything every plugin of the service contributes under [key].
     *
     * @param T the type of the contributions.
     * @param key the key.
     * @return the contributions, complete from [start] on.
     * @since 1.0.0
     */
    public fun <T : Any> collect(key: ContributionKey<T>): Contributions<T>

    /**
     * Adds tasks of this plugin to the coordinated shutdown of the service, registered when the plugin started, with
     * the instance its start returned, such as a pool of connections that a task drains and closes. The
     * phases of Knot order the shutdown: announce, drain, stop, release and flush. Tasks of one phase run concurrently
     * unless a task names the tasks it follows with `after`. Task names are unique within a service; by convention
     * they start with the name of the plugin.
     *
     * @param block the tasks, in the phases of Knot, with the instance of the plugin.
     * @since 1.0.0
     */
    public fun shutdown(block: ShutdownPlanBuilder<*>.(instance: I) -> Unit)

    /**
     * Declares how the plugin starts: [block] runs once, after every plugin this one needs started, on the dispatcher
     * of the service, and returns the instance the plugin provides. A failure of [block] stops the start of the
     * service, and every plugin that already started is stopped again. Exactly one start is required.
     *
     * @param block the start, with the pipeline of the service.
     * @since 1.0.0
     */
    public fun start(block: suspend Pipeline.() -> I)

    /**
     * Declares work that runs once every plugin of the service started, before the service is running, in the order
     * the plugins started, such as binding the listeners of a server so that every route is in place before the first
     * request arrives. A failure of [block] stops the start of the service, and every plugin is stopped again.
     *
     * @param block the work, with the pipeline of the service.
     * @since 1.0.0
     */
    public fun started(block: suspend Pipeline.() -> Unit)
}
