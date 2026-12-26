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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

private const val READER: String = "reader"
private const val PAGE: Int = 1
private val patience = 5.seconds

private fun configOf(name: String, service: String): ControlPlaneConfig = ControlPlaneConfig(
    metadata = ControlPlaneMetadata(name = name),
    service = service,
    section = "clients",
    patch = emptyMap(),
)

private fun flagOf(name: String, service: String): ControlPlaneFlag = ControlPlaneFlag(
    metadata = ControlPlaneMetadata(name = name),
    service = service,
    flag = "checkout",
    rules = emptyList(),
)

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

class ScopedTest : FunSpec({
    context("the configs and flags a service reads without a role binding") {
        test("are its own ones, and those of another service are missing") {
            withCaches { parts ->
                parts.configs.put(configOf(name = FIRST, service = PAYMENTS))
                parts.configs.put(configOf(name = SECOND, service = ORDERS))
                parts.flags.put(flagOf(name = FIRST, service = PAYMENTS))
                parts.flags.put(flagOf(name = SECOND, service = ORDERS))
                val configs = asOrders { parts.configDesk.list() }.getOrNull()
                configs?.run { items.map { config -> config.metadata.name } } shouldBe listOf(SECOND)
                val flags = asOrders { parts.flagDesk.list() }.getOrNull()
                flags?.run { items.map { flag -> flag.metadata.name } } shouldBe listOf(SECOND)
                val hidden = Outcome.Failure(ControlPlaneFailure.Missing)
                asOrders { parts.configDesk.get(FIRST) } shouldBe hidden
                asOrders { parts.flagDesk.get(FIRST) } shouldBe hidden
                asOrders { parts.configDesk.get(SECOND) }.shouldBeInstanceOf<Outcome.Success<*>>()
                checkNotNull(asOperator { parts.configDesk.list() }.getOrNull()).items.size shouldBe 2
            }
        }

        test("stay its own ones on the pages of a list another caller read before") {
            withCaches { parts ->
                parts.configs.put(configOf(name = FIRST, service = PAYMENTS))
                parts.configs.put(configOf(name = SECOND, service = PAYMENTS))
                val page = checkNotNull(asOperator { parts.configDesk.list(limit = PAGE) }.getOrNull())
                val next = checkNotNull(page.next)
                val foreign = checkNotNull(asOrders { parts.configDesk.list(limit = PAGE, token = next) }.getOrNull())
                foreign.items shouldBe emptyList()
                foreign.next shouldBe null
                asOperator { parts.configDesk.list(limit = PAGE, token = next) }
                    .shouldBeInstanceOf<Outcome.Success<*>>()
            }
        }

        test("reach a watch without what another service owns, and leave it when they pass to one") {
            withCaches { parts ->
                val changes = checkNotNull(asOrders { parts.configDesk.watch(after = 1L) }.getOrNull())
                val own = checkNotNull(parts.configs.put(configOf(name = FIRST, service = ORDERS)).getOrNull())
                parts.configs.put(own.copy(service = PAYMENTS))
                val seen = mutableListOf<Change<ControlPlaneConfig>>()
                withTimeout(patience) {
                    changes.first { change ->
                        seen += change
                        change is Change.Deleted
                    }
                }
                seen.filterIsInstance<Change.Put<ControlPlaneConfig>>().map { put -> put.resource.service } shouldBe
                    listOf(ORDERS)
            }
        }
    }

    context("a watch whose caller loses its role") {
        test("is cancelled before it delivers another change") {
            withCaches { parts ->
                val role = roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.WATCH)
                parts.roles.put(role)
                parts.roleBindings.put(bindingOf(name = READER, role = READER, subject = ORDERS_ID))
                awaitThat { parts.bindingCache.snapshot.items.size == 1 && parts.roleCache.snapshot.items.size == 1 }
                val changes = checkNotNull(asOrders { parts.roleDesk.watch(after = null) }.getOrNull())
                val seen = async { changes.toList() }
                awaitThat { parts.roleCache.watchers == 1 }
                parts.roleBindings.delete(name = READER, version = null)
                awaitThat {
                    parts.bindingCache.snapshot.items
                        .isEmpty()
                }
                parts.roles.put(roleOf(SECOND, ControlPlaneKind.ROLES, ControlPlaneVerb.GET))
                val delivered: List<Change<ControlPlaneRole>> = withTimeout(patience) { seen.await() }
                delivered.single().shouldBeInstanceOf<Change.Cancelled>()
                awaitThat { parts.roleCache.watchers == 0 }
            }
        }
    }
})
