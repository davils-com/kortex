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

package com.davils.kortex.agent.fixture

import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.fixture.server.EtcdServer
import com.davils.kortex.testing.withTestService
import com.davils.krypt.keystore.Identity
import com.davils.krypt.tls.TlsContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val callTimeout: Duration = 5.seconds
private val attemptTimeout: Duration = 1.seconds
private val probeInterval: Duration = 2.seconds

internal suspend fun <R> Root.withCluster(
    names: List<String>,
    validity: Duration,
    block: suspend (List<ControlPlaneNode>, EtcdServer) -> R,
): R = EtcdServer.start().use { server ->
    val identities = names.associateWith { identityOf(CONTROL_PLANE) }
    val cluster = Cluster(
        identities = identities,
        validity = validity,
        server = server,
        tls = server.tls(),
    )
    joined(cluster = cluster, waiting = names, joined = emptyList()) { nodes -> block(nodes, server) }
}

private class Cluster(
    val identities: Map<String, Identity>,
    val validity: Duration,
    val server: EtcdServer,
    val tls: TlsContext,
)

private suspend fun <R> Root.joined(
    cluster: Cluster,
    waiting: List<String>,
    joined: List<ControlPlaneNode>,
    block: suspend (List<ControlPlaneNode>) -> R,
): R {
    val name = waiting.firstOrNull() ?: return block(joined)
    val identity = cluster.identities.getValue(name)
    return withTestService(name = CONTROL_PLANE, configure = {
        kaddon {
            install(Etcd) {
                cluster.server.configure(this, cluster.tls) {
                    timeouts {
                        call = callTimeout
                        attempt = attemptTimeout
                        streamProbe = probeInterval
                    }
                }
            }
            controlPlane(
                identity = identity,
                validity = cluster.validity,
                recorded = cluster.identities.values.toList(),
            )
        }
    }) { tested ->
        val node = nodeOf(CONTROL_PLANE, tested)
        joined(cluster = cluster, waiting = waiting.drop(1), joined = joined + node, block = block)
    }
}
