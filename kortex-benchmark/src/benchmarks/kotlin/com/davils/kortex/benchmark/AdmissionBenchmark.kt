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

package com.davils.kortex.benchmark

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.server.admission.AdmissionDecision
import com.davils.kapi.runtime.server.admission.OperationAdmission
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.request.Peer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.listenerAdmissionOf
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlin.time.Duration.Companion.milliseconds

@State(Scope.Benchmark)
class AdmissionBenchmark {
    private var harness: Harness? = null
    private var admission: OperationAdmission? = null
    private val work: Operation = Operation(name = "work", method = "GET", path = "/work") { _ -> reply(OK) }
    private val peer: Peer = Peer()

    @Setup
    fun prepare() {
        val opened = Harness()
        harness = opened
        val capturing = createAddon<AddonContext>(id = "com.acme.capturing") { start { this } }
        val running = opened.start(name = "admission-benchmark") { install(capturing) }
        val context = checkNotNull(running.addon(capturing)) { "The context was not captured" }
        admission = listenerAdmissionOf(context = context, exposure = Exposure.Mesh)
    }

    @TearDown
    fun release() {
        harness?.close()
    }

    @Benchmark
    fun admitAndComplete(): Boolean {
        val opened = checkNotNull(harness) { "No service runs" }
        val held = checkNotNull(admission) { "No admission is open" }
        val decision = opened.immediate { held.admit(operation = work, headers = Headers.Empty, peer = peer) }
        val admitted = decision as? AdmissionDecision.Admitted
        admitted?.run { permit.complete(handlerDuration = HANDLED, status = OK) }
        return admitted != null
    }

    private companion object {
        private const val OK: Int = 200

        private val HANDLED = 1.milliseconds
    }
}
