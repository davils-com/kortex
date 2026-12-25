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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.network.enrollment.EnrollmentFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class MeshPeersTest : FunSpec({
    test("the authority of a peer that refuses, answers nonsense or stays silent is told apart") {
        val refusals = mapOf(
            EnrollmentFailure.Refused to TrustBundleRefusal.Refused,
            EnrollmentFailure.Denied to TrustBundleRefusal.Refused,
            EnrollmentFailure.Malformed to TrustBundleRefusal.Unreadable,
            EnrollmentFailure.Unusable to TrustBundleRefusal.Unreadable,
            EnrollmentFailure.Unreachable to TrustBundleRefusal.Unreachable,
            EnrollmentFailure.Unavailable to TrustBundleRefusal.Unreachable,
        )

        refusals.keys.associateWith(::refusalOf) shouldBe refusals
    }
})
