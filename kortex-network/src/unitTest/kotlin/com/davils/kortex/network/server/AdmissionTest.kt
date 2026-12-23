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

package com.davils.kortex.network.server

import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.validate
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.network.server.internal.admission.algorithmOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

private const val SUBJECT: String = "admission"
private const val PUBLIC_MAX: Int = 1_024
private const val MESH_MAX: Int = 2_048
private const val IPC_INITIAL: Int = 32
private const val SMALL_MAX: Int = 64
private const val SMALLEST: Int = 5
private const val INITIAL: Int = 10
private const val LARGEST: Int = 20
private const val FEW_PROBES: Int = 2
private const val FEW_STREAMS: Int = 3
private const val TOO_LOW: Int = 8
private const val ABOVE_TOO_LOW: Int = 10
private const val NAME_LENGTH: Int = 4
private const val PROBES: String = "probes"
private const val STREAMS: String = "streams"
private const val MAX_LIMIT: String = "maxLimit"
private const val MIN_LIMIT: String = "minLimit"
private const val INITIAL_LIMIT: String = "initialLimit"

private val orders: IpcAddress = IpcAddress.Named(IpcName("orders"))

private val small: ServerAdmission = ServerAdmission(
    mode = AdmissionMode.Off,
    algorithm = AdmissionAlgorithm.Vegas,
    initialLimit = INITIAL,
    minLimit = SMALLEST,
    maxLimit = LARGEST,
    probes = FEW_PROBES,
    streams = FEW_STREAMS,
)

private fun admissionOf(block: AdmissionBuilder.() -> Unit): Admission {
    val builder = AdmissionBuilder(Admission.MESH)
    builder.block()
    return builder.build()
}

private fun problemsOf(block: AdmissionBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = AdmissionBuilder(Admission.MESH)
    builder.block()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.path.toString() to violation.code }
}

private fun serverOf(configure: ServerBuilder.() -> Unit): ServerBuilder {
    val builder = ServerBuilder()
    builder.configure()
    return builder
}

class AdmissionTest : FunSpec({
    context("the defaults") {
        test("differ by the kind of listener and are all enforced") {
            Admission.PUBLIC.maxLimit shouldBe PUBLIC_MAX
            Admission.MESH.maxLimit shouldBe MESH_MAX
            Admission.IPC.initialLimit shouldBe IPC_INITIAL
            Admission.BOOTSTRAP.algorithm shouldBe AdmissionAlgorithm.Fixed
            listOf(Admission.PUBLIC, Admission.MESH, Admission.IPC, Admission.BOOTSTRAP).forEach { admission ->
                admission.mode shouldBe AdmissionMode.Enforce
                admission.validate(SUBJECT).isValid shouldBe true
            }
        }

        test("are changed by the admission block of a listener and kept without one") {
            val changed = serverOf {
                ipc {
                    address = orders
                    admission {
                        mode = AdmissionMode.Observe
                        algorithm = AdmissionAlgorithm.Aimd
                        maxLimit = SMALL_MAX
                    }
                }
            }
            val listener = checkNotNull(changed.build().ipc)
            listener.admission.toString() shouldBe
                "Admission(Observe, Aimd, limit=32 in 8..64, probes=16, streams=1024)"
            val plain = serverOf { ipc { address = orders } }
            checkNotNull(plain.build().ipc).admission shouldBe Admission.IPC
        }

        test("report a wrong admission under the listener") {
            val wrong = serverOf {
                ipc {
                    address = orders
                    admission { probes = 0 }
                }
            }
            val errors = wrong.validate().errors
            errors.map { violation -> violation.path.toString() } shouldBe listOf("ipc.admission.probes")
        }
    }

    context("the bounds") {
        test("take every limit from 1 to the largest and refuse one past it") {
            val widest = admissionOf {
                minLimit = 1
                initialLimit = 1
                maxLimit = AdmissionBuilder.MAX_LIMIT
                probes = AdmissionBuilder.MAX_PROBES
                streams = AdmissionBuilder.MAX_STREAMS
            }
            widest.maxLimit shouldBe AdmissionBuilder.MAX_LIMIT
            problemsOf {
                minLimit = 0
                maxLimit = AdmissionBuilder.MAX_LIMIT + 1
                probes = AdmissionBuilder.MAX_PROBES + 1
                streams = 0
            } shouldContainExactlyInAnyOrder listOf(
                MIN_LIMIT to ViolationCodes.INVALID_ADMISSION,
                MAX_LIMIT to ViolationCodes.INVALID_ADMISSION,
                PROBES to ViolationCodes.INVALID_ADMISSION,
                STREAMS to ViolationCodes.INVALID_ADMISSION,
            )
        }

        test("keep the initial limit between the smallest and the largest") {
            problemsOf {
                minLimit = ABOVE_TOO_LOW
                initialLimit = SMALLEST
                maxLimit = TOO_LOW
            } shouldContainExactlyInAnyOrder listOf(
                MAX_LIMIT to ViolationCodes.INVALID_ADMISSION,
                INITIAL_LIMIT to ViolationCodes.INVALID_ADMISSION,
            )
            problemsOf {
                minLimit = AdmissionBuilder.MAX_LIMIT + 1
                initialLimit = AdmissionBuilder.MAX_LIMIT + 2
                maxLimit = AdmissionBuilder.MAX_LIMIT + 1
                probes = 0
                streams = AdmissionBuilder.MAX_STREAMS + 1
            } shouldContainExactlyInAnyOrder listOf(
                MIN_LIMIT to ViolationCodes.INVALID_ADMISSION,
                MAX_LIMIT to ViolationCodes.INVALID_ADMISSION,
                INITIAL_LIMIT to ViolationCodes.INVALID_ADMISSION,
                PROBES to ViolationCodes.INVALID_ADMISSION,
                STREAMS to ViolationCodes.INVALID_ADMISSION,
            )
            shouldThrow<ValidationException> { admissionOf { probes = 0 } }
        }
    }

    context("the algorithm") {
        test("is the limit of kontinuity the admission names") {
            AdmissionAlgorithm.entries.forEach { algorithm ->
                val admission = admissionOf { this.algorithm = algorithm }
                val limit = algorithmOf(admission)
                val shown = limit.toString().lowercase()
                val named = algorithm.name.lowercase()
                shown shouldContain named.take(n = NAME_LENGTH)
            }
        }
    }

    context("an admission as a value") {
        test("is equal to one with the same settings and names them") {
            val same = admissionOf {}
            same shouldBe Admission.MESH
            same.hashCode() shouldBe Admission.MESH.hashCode()
            same shouldNotBe Admission.IPC
            same shouldNotBe Any()
            same.toString() shouldBe "Admission(Enforce, Gradient2, limit=64 in 16..2048, probes=16, streams=1024)"
        }
    }

    context("the admission in the section server") {
        test("keeps the defaults of the listener for every property it leaves out") {
            val builder = AdmissionBuilder(Admission.IPC)
            ServerAdmission().applyTo(builder)
            builder.build() shouldBe Admission.IPC
            ServerAdmission().toString() shouldContain "mode=default"
        }

        test("sets every property it names") {
            val builder = AdmissionBuilder(Admission.PUBLIC)
            small.applyTo(builder)
            builder.build().toString() shouldBe "Admission(Off, Vegas, limit=10 in 5..20, probes=2, streams=3)"
            small.validate(SUBJECT).isValid shouldBe true
            val copy = ServerAdmission(
                mode = AdmissionMode.Off,
                algorithm = AdmissionAlgorithm.Vegas,
                initialLimit = INITIAL,
                minLimit = SMALLEST,
                maxLimit = LARGEST,
                probes = FEW_PROBES,
                streams = FEW_STREAMS,
            )
            small shouldBe copy
            small.hashCode() shouldBe copy.hashCode()
            small shouldNotBe ServerAdmission()
            small shouldNotBe Any()
            small.toString() shouldContain "mode=Off"
        }

        test("refuses every number out of its bounds") {
            val model = ServerAdmission(
                initialLimit = 0,
                minLimit = AdmissionBuilder.MAX_LIMIT + 1,
                maxLimit = -1,
                probes = 0,
                streams = AdmissionBuilder.MAX_STREAMS + 1,
            )
            val opposite = ServerAdmission(
                initialLimit = AdmissionBuilder.MAX_LIMIT + 1,
                minLimit = 0,
                maxLimit = AdmissionBuilder.MAX_LIMIT + 1,
                probes = AdmissionBuilder.MAX_PROBES + 1,
                streams = 0,
            )
            listOf(model, opposite).forEach { refused ->
                val errors = refused.validate(SUBJECT).errors
                errors.map { violation -> violation.path.toString() } shouldContainExactlyInAnyOrder
                    listOf(INITIAL_LIMIT, MIN_LIMIT, MAX_LIMIT, PROBES, STREAMS)
            }
            ServerHttp().toString() shouldContain "admission=default"
        }
    }
})
