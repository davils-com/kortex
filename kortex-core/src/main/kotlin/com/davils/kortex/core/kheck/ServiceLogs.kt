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

package com.davils.kortex.core.kheck

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.consume.Consumption
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kore.kheck.record.LogEventBuilder
import com.davils.kortex.core.ServiceEvent
import com.davils.kortex.core.ServiceIdentity
import kotlinx.coroutines.CoroutineScope

private const val DEFAULT_CONSUMER: String = "kortex-logging"
private const val SERVICE: String = "service"
private const val VERSION: String = "version"
private const val INSTANCE: String = "instance"
private const val PLUGINS: String = "plugins"
private const val FAILURE: String = "failure"

/**
 * Logs every event of [ServiceEvent.TOPIC] of this bus through [logger], declaring the topic if nobody declared it
 * yet.
 *
 * @param logger the logger.
 * @param owner the scope the consumption ends with, or null to end it only through the returned consumption.
 * @param name the name of the consumer, unique on the bus.
 * @return the consumption.
 * @throws IllegalStateException when the bus no longer runs or already has a consumer of [name].
 * @since 1.0.0
 */
public fun EventBus.logServiceEvents(
    logger: Logger,
    owner: CoroutineScope? = null,
    name: String = DEFAULT_CONSUMER,
): Consumption {
    if (ServiceEvent.TOPIC !in this) declare(ServiceEvent.TOPIC)
    val topic = get(ServiceEvent.TOPIC)
    return topic.consume(name = name, owner = owner) { handle { envelope -> logger.log(envelope.payload) } }
}

/**
 * Logs [event] as a structured record: the start of a service and its shutdown as information, a failed start as
 * an error. The record names the service, its version and its instance, and never a message of a plugin.
 *
 * @param event the event.
 * @since 1.0.0
 */
public fun Logger.log(event: ServiceEvent) {
    when (event) {
        is ServiceEvent.Started -> {
            info {
                identify(event.service)
                field(name = PLUGINS, value = event.plugins.joinToString())
                "The service started"
            }
        }

        is ServiceEvent.StartFailed -> {
            error {
                identify(event.service)
                field(name = FAILURE, value = event.failure.toString())
                "The service did not start"
            }
        }

        is ServiceEvent.Stopping -> {
            info {
                identify(event.service)
                "The service is stopping"
            }
        }
    }
}

private fun LogEventBuilder.identify(service: ServiceIdentity) {
    field(name = SERVICE, value = service.name)
    field(name = VERSION, value = service.version.toString())
    field(name = INSTANCE, value = service.instance.toString())
}
