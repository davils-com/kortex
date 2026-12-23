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

package com.davils.kortex.network.server.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.operation
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.core.criticality.currentCriticality
import com.davils.kortex.core.deadline.currentDeadline
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.trace.currentTrace
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.MeshAuthorizer
import com.davils.kortex.network.server.MeshAuthorizers
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get

internal const val SLOW_PATH: String = "/slow"
internal const val DATABASE: String = "database"

internal fun slow(gates: Gates): Addon<UnconfiguredBuilder, Unconfigured, Gates> = createAddon(id = "com.acme.slow") {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Public)) {
            get(SLOW_PATH) {
                gates.entered.complete(Unit)
                gates.release.await()
                call.respondText("done")
            }
        },
    )
    start { gates }
}

internal fun failingDatabase(): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.acme.database") {
        val down = HealthIndicator { Health.down(ReasonCode.Reported) }
        extend(HealthIndicators, IndicatorContribution(name = DATABASE, indicator = down))
        start { DATABASE }
    }

internal const val TRACED_PATH: String = "/traced"
internal const val UNTRACED: String = "untraced"
internal const val UNBOUNDED: String = "unbounded"
internal const val BOUNDED: String = "bounded"

internal fun traced(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.traced") {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Public, Exposure.Ipc)) {
            get(TRACED_PATH) {
                val trace = currentTrace()
                val deadline = BOUNDED.takeIf { currentDeadline() != null } ?: UNBOUNDED
                val criticality = currentCriticality()?.header
                val shown = listOfNotNull(trace?.traceId ?: UNTRACED, trace?.state.orEmpty(), deadline, criticality)
                call.respondText(shown.joinToString("|"))
            }
        },
    )
    start { TRACED_PATH }
}

internal const val BOOTSTRAPPED_PATH: String = "/bootstrapped"

internal fun bootstrapped(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(
    id = "com.acme.bootstrapped",
) {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Bootstrap)) { get(BOOTSTRAPPED_PATH) { call.respondText(NOBODY) } },
    )
    start { BOOTSTRAPPED_PATH }
}

internal const val WHOAMI_PATH: String = "/whoami"
internal const val NOBODY: String = "nobody"

internal fun whoami(): Addon<UnconfiguredBuilder, Unconfigured, String> = createAddon(id = "com.acme.whoami") {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Public, Exposure.Mesh, Exposure.Ipc)) {
            get(WHOAMI_PATH) { call.respondText(currentPrincipal()?.id ?: NOBODY) }
        },
    )
    start { WHOAMI_PATH }
}

internal const val BROKEN_AUTHORIZER: String = "broken"

internal fun guarded(vararg allowed: String): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.acme.guarded") {
        val permitted = allowed.toSet()
        extend(MeshAuthorizers, MeshAuthorizer { caller -> caller.id in permitted })
        extend(
            MeshAuthorizers,
            MeshAuthorizer { caller ->
                checkNotNull(
                    caller.id.takeUnless { id -> id.endsWith(BROKEN_AUTHORIZER) },
                ).isNotEmpty()
            },
        )
        start { BROKEN_AUTHORIZER }
    }

internal const val LINGERING_PATH: String = "/lingering"

internal fun lingering(gates: Gates): Addon<UnconfiguredBuilder, Unconfigured, Gates> = createAddon(
    id = "com.acme.lingering",
) {
    extend(
        Routes,
        RouteContribution(setOf(Exposure.Ipc)) {
            get(LINGERING_PATH) {
                gates.entered.complete(Unit)
                gates.release.await()
                call.respondText("late")
            }
        },
    )
    start { gates }
}

internal const val BLOCKED_PATH: String = "/blocked"

internal fun blocked(gates: Gates): Addon<UnconfiguredBuilder, Unconfigured, Gates> = createAddon(
    id = "com.acme.blocked",
) {
    val waiting = Operation(name = "blocked", method = "GET", path = BLOCKED_PATH) {
        gates.entered.complete(Unit)
        gates.release.await()
        reply(200)
    }
    extend(Routes, RouteContribution(setOf(Exposure.Public)) { operation(waiting) })
    start { gates }
}
