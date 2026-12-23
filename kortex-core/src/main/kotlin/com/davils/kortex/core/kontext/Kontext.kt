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

package com.davils.kortex.core.kontext

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kontext.core.Container
import com.davils.kontext.core.container
import com.davils.kontext.core.container.ContainerState
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val ID: String = "com.davils.kortex.kontext"

/**
 * The container of kontext of a Kaddon host, configured by [KontextBuilder] and installed with
 * `install(Kontext) { … }`; its id is `com.davils.kortex.kontext`.
 *
 * The container opens when the addon starts, after every addon it binds, with the tracer, the meters, the event bus,
 * the time source and the logger of the addon, on the dispatcher of the host and below the scope of the addon, so that
 * a failure in a coroutine of the container reaches the failure handler of the host. When a declaration of a bound
 * addon fails or the start is cancelled, the container is closed again before the start fails. The container closes
 * when the addon stops, once, whether the host stops or the addon is unloaded or reloaded; a close that leaves
 * instances open makes the stop unclean. Its health is up while the container runs and down otherwise.
 *
 * The addon logs the profile and the size of the container it opened, a bound addon whose instance could not be
 * declared and how many instances failed to close, always without the message of a failure.
 *
 * Kortex never resolves from the container itself, and a caller on the dispatcher of the host resolves with the
 * suspending `await`, because `get` may wait for another thread on the JVM. Nothing global is created: the container
 * belongs to its host alone.
 *
 * The instance is the [Container] of kontext.
 *
 * @since 1.0.0
 */
public val Kontext: Addon<KontextBuilder, KontextConfiguration, Container> =
    createAddon(id = ID, configuration = ::KontextBuilder) {
        val settings = configuration
        val bound = settings.bindings.map { binding -> binding.requiredBy(this) }
        health { opened -> healthOf(opened) }
        stop { opened -> closed(opened, onUnclean = ContainerLog(this)::closeFailed) }
        start { opened(context = this, settings = settings, bound = bound) }
    }

private suspend fun opened(
    context: AddonContext,
    settings: KontextConfiguration,
    bound: List<Binding.Bound<*>>,
): Container {
    val opened = container(settings.profile) {
        tracer = context.tracer
        meters = context.meters
        events = context.events
        timeSource = context.timeSource
        logger = context.logger
        coroutineContext = context.scope.coroutineContext + context.dispatcher
        modules(settings.modules)
    }
    val log = ContainerLog(context)
    var isDeclared = false
    try {
        bound.forEach { binding -> binding.declareIn(container = opened, onFailure = log::bindingFailed) }
        isDeclared = true
        log.opened(settings)
    } finally {
        if (!isDeclared) withContext(NonCancellable) { val _ = opened.close() }
    }
    return opened
}

private fun healthOf(container: Container): HealthStatus {
    val isRunning = container.state.value == ContainerState.Running
    return HealthStatus.Up.takeIf { isRunning } ?: HealthStatus.Down
}

internal suspend fun closed(container: Container, onUnclean: (instances: Int) -> Unit = {}) {
    val report = container.close()
    if (!report.isClean) onUnclean(report.failures.size)
    check(report.isClean) { "${report.failures.size} instances of the container failed to close" }
}
