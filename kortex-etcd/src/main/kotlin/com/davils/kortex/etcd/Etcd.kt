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

package com.davils.kortex.etcd

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.shutdown.etcdClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.bytestring.encodeToByteString

private const val NAME: String = "etcd"

/**
 * The etcd of a service through kvant: a client over mutual TLS in the scope of the service, resolving and
 * handshaking on its dispatcher with the meters, the tracer and the events of its pipeline, reached once when the
 * service starts, checked by the readiness of the service and released by its shutdown.
 *
 * etcd keeps the state of a mesh: the control plane and the authority require this plugin, so that no mesh runs
 * without it, while a service on its own never needs it. The instance is the [EtcdClient] of kvant; a write whose
 * outcome is unknown is reported as such and never sent twice. Nothing of the description is read from the
 * environment or the file system; the password, if any, is a `SecretText` of krypt.
 *
 * The client owns the event loop of its transport, whose threads kvant starts when the client opens and stops when
 * it is released.
 *
 * @since 1.0.0
 */
public val Etcd: Plugin<EtcdBuilder, EtcdConfiguration, EtcdClient> =
    createPlugin(name = NAME, configuration = ::EtcdBuilder) {
        val settings = configuration
        val client = CompletableDeferred<EtcdClient>()
        val indicator = HealthIndicator {
            val opened = client.await()
            opened.healthIndicator().check()
        }
        contribute(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        shutdown { instance -> etcdClient(client = instance, name = NAME) }
        start {
            val opened = clientOf(this, settings)
            refuseInsecure(opened)
            client.complete(opened)
            if (settings.isConnectedOnStart) connect(opened, settings.probe)
            opened
        }
    }

private fun clientOf(pipeline: Pipeline, settings: EtcdConfiguration): EtcdClient =
    settings.connector.connect(pipeline.scope, pipeline.dispatcher) {
        settings.description(this)
        tls(settings.tls)
        authentication = settings.authentication
        telemetry {
            meters(pipeline.meters)
            events(pipeline.events)
            tracer = pipeline.tracer
        }
    }

private fun refuseInsecure(client: EtcdClient) {
    if (!client.configuration.isInsecureTransportAllowed) return
    client.close()
    error("The description of etcd switches plaintext on, which Kortex refuses")
}

private suspend fun connect(client: EtcdClient, probe: String) {
    val health = client.healthIndicator().check()
    val read = attempt {
        client.kv.get(probe.encodeToByteString()) {
            isCountOnly = true
            isSerializable = true
        }
    }
    val failure = read.failureOrNull()
    val isAdmitted = health.status == HealthStatus.Up && failure == null
    if (isAdmitted) return
    client.close()
    val reasons = listOfNotNull<Any>(health, failure)
    error("etcd could not be reached or refused the service: ${reasons.joinToString()}")
}
