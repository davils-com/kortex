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

package com.davils.kortex.agent

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.agent.fixture.BreakingProxy
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.coordinated
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val PAYMENTS: String = "payments"
private const val LEASE: String = "bookings"
private const val INTERRUPTED: String = "interrupted"
private const val UNDISTURBED: String = "undisturbed"

private val patience = 60.seconds
private val stored = 1.seconds

private suspend fun Coordination.claimed(fence: Fence, key: String): Outcome<Claim, CoordinationFailure> =
    claim(lease = LEASE, fence = fence, key = key, retention = 1.minutes)

class CoordinationIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a claim whose connection breaks after the control plane stored it") {
        test("is reported as unknown and never as taken by another") {
            val root = Root.create()
            root.withControlPlane(validity = 10.minutes) { node ->
                BreakingProxy(node.meshPort).use { proxy ->
                    val member = Member(controlPlane = proxy.port, extra = { install(coordinated) })
                    root.withMember(PAYMENTS, node, member) { payments ->
                        val coordination = checkNotNull(payments.addon(coordinated)).invoke()
                        coroutineScope {
                            val campaign = coordination.campaign(lease = LEASE, holder = PAYMENTS, ttl = 1.minutes)
                            val leading = campaign.stateIn(this).filterIsInstance<Leadership.Leading>()
                            val fence = withTimeout(patience) { leading.first() }.fence
                            proxy.withholdAnswers()
                            val claiming = async { coordination.claimed(fence, INTERRUPTED) }
                            delay(stored)
                            proxy.breakConnections()
                            val unknown = Outcome.Failure(CoordinationFailure.Indeterminate)
                            withTimeout(patience) { claiming.await() } shouldBe unknown
                            coordination.claimed(fence, INTERRUPTED) shouldBe Outcome.Success(Claim.TAKEN)
                            coordination.claimed(fence, UNDISTURBED) shouldBe Outcome.Success(Claim.CLAIMED)
                            coordination.claimed(fence, UNDISTURBED) shouldBe Outcome.Success(Claim.TAKEN)
                            coroutineContext.job.children.forEach { child -> child.cancel() }
                        }
                    }
                }
            }
        }
    }
})
