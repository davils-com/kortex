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

package com.davils.kortex.controlplane

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.konnect.core.port.Port
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.withCaller
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.fixture.server.EtcdServer
import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRolesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleResult
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 300_000L
private const val KEPT: String = "kept"
private const val NEW: String = "new"

private val patience = 60.seconds
private val beat = 200.milliseconds
private val lost: List<String> = List(size = 10) { index -> "lost-$index" }

private fun roleOf(name: String): ControlPlaneRole = ControlPlaneRole(
    metadata = ControlPlaneMetadata(name = name),
    rules = listOf(ControlPlaneRule(kinds = listOf(ControlPlaneKind.ROLES), verbs = listOf(ControlPlaneVerb.LIST))),
)

private suspend fun ControlPlaneAccessClient.put(name: String) {
    val _ = putRole(name, roleOf(name)).shouldBeInstanceOf<ControlPlanePutRoleResult.Ok>()
}

private fun ControlPlaneListRolesResult.Ok.names(): Set<String> {
    val names = body.items.map { role -> role.metadata.name }
    return names.toSet()
}

private suspend fun ControlPlaneAccessClient.awaitRoles(names: Set<String>): Long = withTimeout(patience) {
    var listed = listRoles() as? ControlPlaneListRolesResult.Ok
    while (listed == null || listed.names() != names) {
        delay(beat)
        listed = listRoles() as? ControlPlaneListRolesResult.Ok
    }
    listed.body.resourceVersion
}

private suspend fun <R> withControlPlane(pki: TestPki, etcd: EtcdServer, block: suspend (Int) -> R): R {
    val tls = pki.meshServer(CONTROL_PLANE)
    val client = etcd.tls()
    return withTestService(name = CONTROL_PLANE, configure = {
        kaddon {
            install(Server) {
                drainTimeout = 1.seconds
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    this.tls = tls
                }
            }
            install(Etcd) { etcd.configure(this, client) }
            install(ControlPlane) {
                trustDomain = pki.trustDomain.name
                admin(pki.idOf(OPERATOR).text)
                leadership = 2.seconds
            }
        }
    }) { tested -> block(checkNotNull(checkNotNull(tested.addon(Server)).meshPort)) }
}

class RestoreIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a running control plane whose etcd is restored from a backup").config(enabledIf = { Docker.isAvailable }) {
        test("serves what the backup holds and cancels a watch from a revision that is gone") {
            val pki = TestPki.create()
            EtcdServer.startRestorable().use { etcd ->
                withControlPlane(pki, etcd) { port ->
                    pki.withCaller(OPERATOR, port) { clients ->
                        val access = ControlPlaneAccessClient(clients.api(CONTROL_PLANE))
                        access.put(KEPT)
                        val backup = etcd.backup()
                        lost.forEach { name -> access.put(name) }
                        val before = access.awaitRoles(lost.toSet() + KEPT)
                        etcd.restore(backup)
                        val after = access.awaitRoles(setOf(KEPT))
                        (after < before) shouldBe true
                        val events = access.watchRolesStream(resourceVersion = before)
                        val first = withTimeout(patience) { events.first() }
                        val event = first.shouldBeInstanceOf<StreamEvent.Item<ControlPlaneRoleEvent>>().value
                        event.type shouldBe ControlPlaneEventType.CANCELLED
                        access.put(NEW)
                        access.awaitRoles(setOf(KEPT, NEW))
                    }
                }
            }
        }
    }
})
