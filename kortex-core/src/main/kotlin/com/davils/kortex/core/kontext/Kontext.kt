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

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kontext.core.Container
import com.davils.kontext.core.container
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import kotlinx.coroutines.CompletableDeferred

private const val NAME: String = "kontext"
private const val CLOSE_TASK: String = "kontext.close"

/**
 * The container of kontext of a service, configured by [KontextBuilder].
 *
 * The container starts after every plugin it binds, on the dispatcher and with the tracer, the meters, the event bus
 * and the time source of the service, contributes itself as a health indicator of the readiness and closes in the
 * release phase of the shutdown, after the plugins that use it stopped; a close that leaves instances open fails
 * that task of the shutdown. Kortex never resolves from the container itself, and a caller on the dispatcher of the
 * service resolves with the suspending `await`, because `get` may wait for another thread on the JVM. Nothing global
 * is created: the container belongs to the service alone.
 *
 * The instance is the [Container] of kontext.
 *
 * @since 1.0.0
 */
public val Kontext: Plugin<KontextBuilder, KontextConfiguration, Container> =
    createPlugin(name = NAME, configuration = ::KontextBuilder) {
        val settings = configuration
        val bound = settings.bindings.map { binding -> binding.requiredBy(this) }
        val started = CompletableDeferred<Container>()
        val indicator = HealthIndicator { started.await().check() }
        contribute(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        shutdown { opened ->
            release {
                task(CLOSE_TASK) { action { closed(opened) } }
            }
        }
        start {
            val opened = containerOf(this, settings)
            bound.forEach { binding -> binding.declareIn(opened) }
            started.complete(opened)
            opened
        }
    }

private suspend fun containerOf(pipeline: Pipeline, settings: KontextConfiguration): Container =
    container(settings.profile) {
        tracer = pipeline.tracer
        meters = pipeline.meters
        events = pipeline.events
        timeSource = pipeline.timeSource
        coroutineContext = pipeline.dispatcher
        modules(settings.modules)
    }

internal suspend fun closed(container: Container) {
    val report = container.close()
    check(report.isClean) { "${report.failures.size} instances of the container failed to close" }
}
