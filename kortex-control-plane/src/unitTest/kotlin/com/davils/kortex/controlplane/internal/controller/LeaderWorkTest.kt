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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.controlplane.internal.controller

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.codeOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kvant.concurrency.CoordinationException
import com.davils.kvant.concurrency.CoordinationFailure
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.StatusCode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 60_000L
private const val CELL: String = "default"

private fun Parts.controllerOf(held: Leadership, hooks: ControllerHooks): EndpointController = EndpointController(
    client = client,
    instances = instances,
    slices = endpointSlices,
    leadership = 2.seconds,
    origin = ControlPlaneOrigin(cell = CELL, region = CELL),
    clock = Clock.System,
    held = held,
    hooks = hooks,
)

private suspend fun Parts.servicesWithEndpoints(): List<String> {
    val listed = endpointSlices.list().getOrNull()
    return listed?.items.orEmpty().map { slice -> slice.service }
}

class LeaderWorkTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the work of the leader") {
        test("goes on and stays with this leader while one piece of it fails and another one never answers") {
            withParts { parts, _ ->
                val events = CopyOnWriteArrayList<ControlPlaneEvent>()
                val worked = AtomicInt(0)
                val held = Leadership()
                val tasks = listOf(
                    LeaderTask(name = "failing") { _ -> error("The analysis of a rollout broke") },
                    LeaderTask(name = "silent") { _ -> awaitCancellation() },
                    LeaderTask(name = "working") { _ -> worked += 1 },
                )
                coroutineScope {
                    val controller = parts.controllerOf(held, ControllerHooks(tasks = tasks, report = events::add))
                    val running = launch { controller.run() }
                    awaitThat { worked.load() > 1 }
                    parts.instances.put(instanceOf(FIRST))
                    withTimeout(5.seconds) {
                        while (parts.servicesWithEndpoints() != listOf(ORDERS)) delay(10.milliseconds)
                    }
                    val before = worked.load()
                    awaitThat { worked.load() > before + 1 }
                    held.isLeading shouldBe true
                    events.map { event -> event.toString() } shouldBe listOf("LeaderWorkFailed(failing)")
                    running.cancelAndJoin()
                }
            }
        }

        test("opens a watch of the instances again that etcd ended") {
            withParts { parts, broken ->
                coroutineScope {
                    broken.failing = setOf("watch")
                    val running = launch { parts.controllerOf(Leadership(), ControllerHooks()).run() }
                    awaitThat { broken.calls.getOrDefault("watch", 0) >= 2 }
                    running.cancelAndJoin()
                }
            }
        }

        test("tells why etcd refuses it the leadership and leads as soon as it may") {
            withParts { parts, broken ->
                val events = CopyOnWriteArrayList<ControlPlaneEvent>()
                val held = Leadership()
                coroutineScope {
                    broken.failing = setOf("txn")
                    val running = launch { parts.controllerOf(held, ControllerHooks(report = events::add)).run() }
                    awaitThat { events.isNotEmpty() }
                    held.isLeading shouldBe false
                    broken.failing = emptySet()
                    awaitThat { held.isLeading }
                    val refused = events.single() as ControlPlaneEvent.LeadershipFailed
                    refused.code shouldBe EtcdFailure.Unreachable.description
                    running.cancelAndJoin()
                }
            }
        }
    }

    context("the code of a refused leadership") {
        test("names the error of etcd or a constant description and never a message") {
            val denied = EtcdFailure.Server(error = ServerError.PERMISSION_DENIED, code = StatusCode.PERMISSION_DENIED)
            codeOf(EtcdException(denied)) shouldBe "PERMISSION_DENIED"
            codeOf(CoordinationException(CoordinationFailure.NotHeld)) shouldBe "the mutex is not held"
            codeOf(IllegalStateException("a secret")) shouldBe "unexpected"
        }
    }
})
