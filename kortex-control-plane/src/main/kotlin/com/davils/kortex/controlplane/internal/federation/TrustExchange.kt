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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import kotlin.time.Duration

internal class TrustExchange(private val parts: Parts, private val peers: Peers?, private val patience: Duration) {
    private val check: BundleCheck? = parts.federation?.takeIf { found -> found.isFederated }

    suspend fun exchanged(peering: ControlPlanePeering, status: PeerStatus, fence: Fence) {
        val asked = peers?.takeIf { check != null }
        val answer = asked?.let { found -> offeredWithin(patience) { found.bundleOf(peering) } }
        val offered = answer?.getOrNull()
        val read = parts.trustBundles.get(peering.cell)
        val isRead = read is Outcome.Success || read.failureOrNull() == ControlPlaneFailure.Missing
        check(isRead) { "The trust bundle of a peer could not be read" }
        val stored = read.getOrNull()?.run { trusted(resource, peering, fence) }
        val refusal = refusalOf(offered = offered, stored = stored, told = answer?.failureOrNull())
        told(peering, status, refusal)
        val next = offered.takeIf { refusal == null } ?: stored
        next?.let { bundle -> stamped(bundle = bundle, stored = stored, peering = peering, fence = fence) }
    }

    private suspend fun trusted(
        stored: ControlPlaneTrustBundle,
        peering: ControlPlanePeering,
        fence: Fence,
    ): ControlPlaneTrustBundle? {
        val isNamed = stored.trustDomain == peering.trustDomain
        val isTrusted = isNamed && check != null && check.refusalOf(stored) == null
        if (!isTrusted) dropped(stored, fence)
        return stored.takeIf { isTrusted }
    }

    private suspend fun dropped(stored: ControlPlaneTrustBundle, fence: Fence) {
        val metadata = stored.metadata
        val deleted = parts.trustBundles.delete(name = metadata.name, version = metadata.resourceVersion, fence = fence)
        check(deleted is Outcome.Success) { "A trust bundle that is no longer trusted could not be removed" }
    }

    private suspend fun stamped(
        bundle: ControlPlaneTrustBundle,
        stored: ControlPlaneTrustBundle?,
        peering: ControlPlanePeering,
        fence: Fence,
    ) {
        val version = stored?.run { metadata.resourceVersion }
        val wanted = bundle.copy(
            metadata = ControlPlaneMetadata(name = peering.cell, resourceVersion = version),
            cell = peering.cell,
            region = peering.region,
        )
        if (wanted == stored) return
        val put = parts.trustBundles.put(resource = wanted, fence = fence)
        check(put is Outcome.Success) { "The trust bundle of a peer could not be written" }
    }

    private suspend fun refusalOf(
        offered: ControlPlaneTrustBundle?,
        stored: ControlPlaneTrustBundle?,
        told: TrustBundleRefusal?,
    ): TrustBundleRefusal? {
        val judged = offered?.let { bundle ->
            check?.refusalOf(bundle) ?: TrustBundleRefusal.Outdated.takeIf { isOutdated(bundle, stored) }
        }
        return TrustBundleRefusal.MissingRoots.takeIf { check == null }
            ?: TrustBundleRefusal.MissingClients.takeIf { peers == null }
            ?: told
            ?: TrustBundleRefusal.Unreachable.takeIf { offered == null }
            ?: judged
    }

    private fun isOutdated(offered: ControlPlaneTrustBundle, stored: ControlPlaneTrustBundle?): Boolean {
        if (stored == null) return false
        val isSame = stored.sequence == offered.sequence && stored.certificates == offered.certificates
        return !isSame && offered.sequence <= stored.sequence
    }

    private fun told(peering: ControlPlanePeering, status: PeerStatus, refusal: TrustBundleRefusal?) {
        val isNew = refusal != status.refusal
        status.refusal = refusal
        val event = refusal?.let { reason -> ControlPlaneEvent.TrustBundleRefused(peering.cell, reason) }
        event?.takeIf { isNew }?.let(parts.report)
    }
}
