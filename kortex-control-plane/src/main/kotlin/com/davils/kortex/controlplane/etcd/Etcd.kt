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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.etcd

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.HealthStatus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.etcd.internal.AlarmWatch
import com.davils.kortex.controlplane.etcd.internal.log
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val ID: String = "com.davils.kortex.etcd"

private val PATIENCE: Duration = 20.seconds

private val UNANSWERED: String = "etcd did not answer within $PATIENCE; a closed port, a wrong address and a " +
    "certificate one side does not trust end like this, and the log of kvant.core tells them apart"

/**
 * The etcd of a service through kvant: a client over mutual TLS in the scope of the service, resolving and
 * handshaking on its dispatcher with the meters, the tracer and the events of its context, reached once when the
 * service starts, checked by the readiness of the service and released by its shutdown. A service starts while etcd has
 * an alarm, such as a used up quota, as long as etcd answers reads; while an alarm
 * lasts, the addon publishes it once a minute as [EtcdEvent.AlarmRaised], which is logged with its reason.
 *
 * etcd keeps the state of a mesh: the control plane and the authority require this addon, so that no mesh runs
 * without it, while a service on its own never needs it. The instance is the [EtcdClient] of kvant; a write whose
 * outcome is unknown is reported as such and never sent twice. Nothing of the description is read from the
 * environment or the file system; the password, if any, is a `SecretText` of krypt.
 *
 * The client owns the event loop of its transport, whose threads kvant starts when the client opens and stops when
 * it is released.
 *
 * @since 1.0.0
 */
public val Etcd: Addon<EtcdBuilder, EtcdConfiguration, EtcdClient> =
    createAddon(id = ID, configuration = ::EtcdBuilder) {
        val settings = configuration
        val client = CompletableDeferred<EtcdClient>()
        val indicator = HealthIndicator {
            val opened = client.await()
            opened.healthIndicator().check()
        }
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        stop { instance -> instance.shutdown() }
        extend(EventLogs, EventLog(EtcdEvent.TOPIC) { event -> log(event) })
        start {
            explained {
                val opened = clientOf(this, settings)
                refuseInsecure(opened)
                client.complete(opened)
                if (settings.isConnectedOnStart) connect(opened, settings.probe)
                val emitter = Emitter(events, EtcdEvent.TOPIC)
                val alarms = AlarmWatch(client = opened) { event -> emitter.send(event) }
                scope.launch(dispatcher) { alarms.run() }
                opened
            }
        }
    }

private fun clientOf(context: AddonContext, settings: EtcdConfiguration): EtcdClient =
    settings.connector.connect(context.scope, context.dispatcher) {
        logger = context.logger
        failures = context.failures
        settings.description(this)
        tls(settings.tls)
        authentication = settings.authentication
        telemetry {
            meters(context.meters)
            events(context.events)
            tracer = context.tracer
        }
    }

private fun refuseInsecure(client: EtcdClient) {
    if (!client.configuration.isInsecureTransportAllowed) return
    client.close()
    throw StartRefusedException("The description of etcd switches plaintext on, which Kortex refuses")
}

private suspend fun connect(client: EtcdClient, probe: String) {
    val refusal = withTimeoutOrNull(PATIENCE) { refusalOf(client, probe).orEmpty() } ?: UNANSWERED
    if (refusal.isEmpty()) return
    client.close()
    throw StartRefusedException(refusal)
}

private suspend fun refusalOf(client: EtcdClient, probe: String): String? {
    val health = client.healthIndicator().check()
    val read = attempt {
        client.kv.get(probe.encodeToByteString()) {
            isCountOnly = true
            isSerializable = true
        }
    }
    val failure = read.failureOrNull()
    val isAdmitted = health.status != HealthStatus.Down && failure == null
    val reasons = listOfNotNull<Any>(health, failure)
    return "etcd could not be reached or refused the service: ${reasons.joinToString()}".takeUnless { isAdmitted }
}
