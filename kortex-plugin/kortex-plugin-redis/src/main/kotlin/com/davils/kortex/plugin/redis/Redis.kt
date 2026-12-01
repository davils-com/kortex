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

package com.davils.kortex.plugin.redis

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kredis.core.Client
import com.davils.kredis.core.redis
import com.davils.kredis.shutdown.redis
import kotlinx.coroutines.CompletableDeferred

private const val NAME: String = "redis"

/**
 * The Redis client of a service on kredis: built in the scope and on the dispatcher of the service with the meters,
 * the tracer, the events and the clock of its pipeline, reached once when the service starts, checked by the
 * readiness of the service and drained and closed by its shutdown.
 *
 * The instance is the [Client] of kredis. Nothing of the description is read from the environment or the file system;
 * secrets are `SecretText`s of krypt or come from the credentials provider of the application.
 *
 * @since 1.0.0
 */
public val Redis: Plugin<RedisBuilder, RedisConfiguration, Client> =
    createPlugin(name = NAME, configuration = ::RedisBuilder) {
        val settings = configuration
        val client = CompletableDeferred<Client>()
        val indicator = HealthIndicator { client.await().check() }
        contribute(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        shutdown { instance -> redis(client = instance, drainTimeout = settings.drainTimeout, name = NAME) }
        start {
            clientOf(this, settings).also { built ->
                client.complete(built)
                if (settings.isConnectedOnStart) connect(built)
            }
        }
    }

private fun clientOf(pipeline: Pipeline, settings: RedisConfiguration): Client =
    redis(scope = pipeline.scope, dispatcher = pipeline.dispatcher) {
        telemetry {
            meters = pipeline.meters
            tracer = pipeline.tracer
            events = pipeline.events
            clock = pipeline.clock
            timeSource = pipeline.timeSource
        }
        settings.description(this)
    }

private suspend fun connect(client: Client) {
    val failure = client.connect().failureOrNull() ?: return
    client.close()
    error("Redis could not be reached: $failure")
}
