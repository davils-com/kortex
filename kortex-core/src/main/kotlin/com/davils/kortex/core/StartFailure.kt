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

/**
 * Why a service did not start.
 *
 * @since 1.0.0
 */
public sealed interface StartFailure {
    /**
     * The service was already started, or its start is running.
     *
     * @since 1.0.0
     */
    public object AlreadyStarted : StartFailure {
        override fun toString(): String = "AlreadyStarted"
    }

    /**
     * The coordinated shutdown of the service already began, so nothing starts any more.
     *
     * @since 1.0.0
     */
    public object ShuttingDown : StartFailure {
        override fun toString(): String = "ShuttingDown"
    }

    /**
     * The start of a plugin failed. Every plugin that had started was stopped again.
     *
     * @property plugin the name of the plugin.
     * @property cause what the start of the plugin threw. Its message comes from the code of the plugin and may carry
     *   anything, so it is never shown by [toString].
     * @since 1.0.0
     */
    public class PluginFailed(public val plugin: String, public val cause: Throwable) : StartFailure {
        override fun equals(other: Any?): Boolean =
            other is PluginFailed && other.plugin == plugin && other.cause == cause

        override fun hashCode(): Int = listOf(plugin, cause).hashCode()

        override fun toString(): String = "PluginFailed(plugin=$plugin, cause=${cause.javaClass.simpleName})"
    }

    /**
     * The coordinated shutdown refused the tasks of a plugin, such as for a task name another plugin already uses.
     * Every plugin that had started was stopped again.
     *
     * @property plugin the name of the plugin.
     * @since 1.0.0
     */
    public class ShutdownRefused(public val plugin: String) : StartFailure {
        override fun equals(other: Any?): Boolean = other is ShutdownRefused && other.plugin == plugin

        override fun hashCode(): Int = plugin.hashCode()

        override fun toString(): String = "ShutdownRefused(plugin=$plugin)"
    }
}
