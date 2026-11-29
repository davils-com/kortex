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

import com.davils.knot.shutdown.Shutdown
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.random.Entropy
import com.davils.kortex.core.ServiceIdentity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock
import kotlin.time.TimeSource

/**
 * The pipeline of a service: everything a plugin may use while it starts and runs. A plugin takes all it needs from
 * here and from its dependencies, and from nowhere else.
 *
 * Thread-safe. Every value is shared by all plugins of the service, except [scope], which belongs to the plugin.
 *
 * @since 1.0.0
 */
public interface Pipeline {
    /**
     * The identity of the service.
     *
     * @since 1.0.0
     */
    public val identity: ServiceIdentity

    /**
     * The scope of the plugin, a child of the scope of the service: every coroutine the plugin keeps running belongs
     * here. A failure in it stays with the plugin, and the scope is cancelled once the service stopped.
     *
     * @since 1.0.0
     */
    public val scope: CoroutineScope

    /**
     * The dispatcher the service was given, for the work of the plugin and the libraries it builds on.
     *
     * @since 1.0.0
     */
    public val dispatcher: CoroutineDispatcher

    /**
     * The event bus of the service.
     *
     * @since 1.0.0
     */
    public val events: EventBus

    /**
     * The meters of the service.
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry

    /**
     * The tracer of the service.
     *
     * @since 1.0.0
     */
    public val tracer: Tracer

    /**
     * The clock of the service, for every wall-clock time.
     *
     * @since 1.0.0
     */
    public val clock: Clock

    /**
     * The time source of the service, for every duration and deadline.
     *
     * @since 1.0.0
     */
    public val timeSource: TimeSource.WithComparableMarks

    /**
     * The secure randomness of the service, for identifiers, jitter, elections and balancing.
     *
     * @since 1.0.0
     */
    public val entropy: Entropy

    /**
     * The coordinated shutdown of the service. A plugin declares its tasks with [PluginSetup.shutdown] instead of
     * registering them here.
     *
     * @since 1.0.0
     */
    public val shutdown: Shutdown
}
