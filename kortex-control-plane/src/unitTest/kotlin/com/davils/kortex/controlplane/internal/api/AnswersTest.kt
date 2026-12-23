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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.policyOf
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val REVISION: Long = 7L

private fun shown(type: ControlPlaneEventType, revision: Long, name: String?, resource: Any?): String =
    listOf(type, revision, name, resource?.let { "resource" }).joinToString(separator = "|")

class AnswersTest : FunSpec({
    context("an event of a watch") {
        test("names the type, the revision and, for a put or a deletion, the resource") {
            val kind = Kinds.accessPolicies
            eventOf(kind, Change.Put(REVISION, policyOf(FIRST)), ::shown) shouldBe "put|7|first|resource"
            eventOf(kind, Change.Deleted(REVISION, FIRST), ::shown) shouldBe "deleted|7|first|null"
            eventOf(kind, Change.Cancelled(REVISION), ::shown) shouldBe "cancelled|7|null|null"
            eventOf(kind, Change.Bookmark(REVISION), ::shown) shouldBe "bookmark|7|null|null"
        }
    }
})
