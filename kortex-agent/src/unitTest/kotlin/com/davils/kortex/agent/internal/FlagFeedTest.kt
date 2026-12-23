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

package com.davils.kortex.agent.internal

import com.davils.kortex.core.flags.FlagBucket
import com.davils.kortex.core.flags.FlagRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagRuleBucket
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first

private const val SERVICE: String = "orders"
private const val CHECKOUT: String = "new-checkout"
private const val SHARE: Int = 2_500
private const val OFF: String = "false"
private const val PEPPER: String = "pepper"

private fun flagOf(name: String, service: String = SERVICE, rules: List<ControlPlaneFlagRule> = emptyList()) =
    ControlPlaneFlag(
        metadata = ControlPlaneMetadata(name = name),
        service = service,
        flag = CHECKOUT,
        rules = rules,
    )

class FlagFeedTest : FunSpec({
    context("the flags of a service") {
        test("are those of its own service, the first by name per flag, with the rules the control plane names") {
            val feed = FlagFeed(SERVICE)
            feed.definitions().first() shouldBe emptyList()
            val rules = listOf(
                ControlPlaneFlagRule(
                    value = "true",
                    versions = listOf("2.0.0"),
                    cells = listOf("cell-a"),
                    regions = listOf("eu"),
                    zones = listOf("zone-a"),
                    basisPoints = SHARE,
                    bucket = ControlPlaneFlagRuleBucket.SUBJECT,
                ),
                ControlPlaneFlagRule(value = OFF, bucket = ControlPlaneFlagRuleBucket.INSTANCE),
                ControlPlaneFlagRule(value = OFF),
            )
            val flags = listOf(
                flagOf("b-checkout"),
                flagOf("a-checkout", rules = rules).copy(salt = PEPPER, fallback = OFF),
                flagOf("payments-checkout", service = "payments"),
            )
            feed.update(flags.associateBy { flag -> flag.metadata.name })
            val delivered = feed.definitions().first()
            val definition = delivered.single()
            definition.name shouldBe CHECKOUT
            definition.salt shouldBe PEPPER
            definition.fallback shouldBe OFF
            definition.rules.first() shouldBe FlagRule(
                value = "true",
                versions = setOf("2.0.0"),
                cells = setOf("cell-a"),
                regions = setOf("eu"),
                zones = setOf("zone-a"),
                basisPoints = SHARE,
                bucket = FlagBucket.Subject,
            )
            val others = definition.rules.drop(1)
            others.map { rule -> rule.bucket } shouldBe listOf(FlagBucket.Instance, FlagBucket.Instance)
            definitionOf(flagOf("c-checkout")).salt shouldBe "c-checkout"
        }
    }
})
