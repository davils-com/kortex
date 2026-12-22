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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kvant.concurrency.CoordinationException
import com.davils.kvant.concurrency.CoordinationFailure
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.StatusCode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val lost: List<CoordinationFailure> = listOf(
    CoordinationFailure.SessionExpired,
    CoordinationFailure.NotHeld,
    CoordinationFailure.NotLeader,
    CoordinationFailure.AttemptsExhausted,
)

private val code: StatusCode = StatusCode.entries.first()

private val unavailable: List<EtcdFailure> = listOf(
    EtcdFailure.Compacted(1L),
    EtcdFailure.Transport(code),
    EtcdFailure.Unreachable,
    EtcdFailure.DeadlineExceeded,
    EtcdFailure.Closed,
)

class CoordinatedTest : FunSpec({
    context("work on a session of etcd") {
        test("returns its result and turns every failure of etcd and of kvant into a failure of the control plane") {
            coordinated { 1 } shouldBe Outcome.Success(1)
            coordinated { throw EtcdException(EtcdFailure.Malformed) } shouldBe
                Outcome.Failure(ControlPlaneFailure.Indeterminate)
            coordinated { throw EtcdException(EtcdFailure.OutcomeUnknown(code)) } shouldBe
                Outcome.Failure(ControlPlaneFailure.Indeterminate)
            coordinated { throw EtcdException(EtcdFailure.Refused(ViolationCode.DUPLICATE)) } shouldBe
                Outcome.Failure(ControlPlaneFailure.Invalid)
            unavailable.forEach { failure ->
                coordinated { throw EtcdException(failure) } shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
            }
            lost.forEach { failure ->
                coordinated { throw CoordinationException(failure) } shouldBe
                    Outcome.Failure(ControlPlaneFailure.Unavailable)
            }
        }
    }
})
