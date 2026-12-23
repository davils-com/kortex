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

package com.davils.kortex.network.server

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.server.admission.AdmissionDecision
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.request.Peer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf

private const val OK: Int = 200

private val Capturing = createAddon<AddonContext>(id = "com.acme.capturing") { start { this } }

private val work: Operation = Operation(name = "work", method = "GET", path = "/work") { _ -> reply(OK) }

class ListenerAdmissionsTest : FunSpec({
    context("the admission of the benchmarks") {
        test("admits a call on every kind of listener with its defaults") {
            withTestService(configure = { kaddon { install(Capturing) } }) { tested ->
                val context = checkNotNull(tested.addon(Capturing))
                Exposure.entries.forEach { exposure ->
                    val admission = listenerAdmissionOf(context = context, exposure = exposure)
                    val decision = admission.admit(operation = work, headers = Headers.Empty, peer = Peer())
                    val admitted = decision.shouldBeInstanceOf<AdmissionDecision.Admitted>()
                    admitted.permit.release()
                }
            }
        }
    }
})
