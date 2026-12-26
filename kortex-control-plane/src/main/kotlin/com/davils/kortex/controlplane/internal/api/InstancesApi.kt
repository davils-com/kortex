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
import com.davils.kore.core.outcome.map
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.access.Caller
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Stored
import com.davils.kortex.controlplane.internal.registry.then
import com.davils.kortex.controlplane.internal.registry.unreadOf
import com.davils.kortex.controlplane.internal.rollout.runningOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneHeartbeat
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListInstancesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchInstancesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneInstancesService
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.seconds
import com.davils.kortex.controlplane.internal.staged.isProgressing as isStaging

internal class InstancesApi(private val parts: suspend () -> Parts) : ControlPlaneInstancesService {
    override suspend fun listInstances(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListInstancesResponse = listed(
        outcome = parts().instanceDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListInstancesResponse.Ok(
                ControlPlaneInstanceList(
                    items = found.items,
                    resourceVersion = found.revision,
                    `continue` = found.next,
                ),
            )
        },
        forbidden = ControlPlaneListInstancesResponse::Forbidden,
        gone = ControlPlaneListInstancesResponse::Gone,
        unavailable = ControlPlaneListInstancesResponse::ServiceUnavailable,
    )

    override suspend fun watchInstances(resourceVersion: Long?): ControlPlaneWatchInstancesResponse = watched(
        outcome = parts().instanceDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchInstancesResponse.Ok(
                changes.map { change -> eventOf(Kinds.instances, change, ::ControlPlaneInstanceEvent) },
            )
        },
        forbidden = ControlPlaneWatchInstancesResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchInstancesResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchInstancesResponse::ServiceUnavailable,
    )

    override suspend fun getInstance(name: String, minResourceVersion: Long?): ControlPlaneGetInstanceResponse = got(
        outcome = owned(name = name, verb = ControlPlaneVerb.GET) { stored -> Outcome.Success(stored.resource) },
        ok = ControlPlaneGetInstanceResponse::Ok,
        forbidden = ControlPlaneGetInstanceResponse::Forbidden,
        notFound = ControlPlaneGetInstanceResponse::NotFound,
        unavailable = ControlPlaneGetInstanceResponse::ServiceUnavailable,
    )

    override suspend fun putInstance(name: String, body: ControlPlaneInstance): ControlPlanePutInstanceResponse =
        written(
            outcome = registered(name = name, instance = body),
            ok = ControlPlanePutInstanceResponse::Ok,
            writes = Writes(
                badRequest = ControlPlanePutInstanceResponse::BadRequest,
                forbidden = ControlPlanePutInstanceResponse::Forbidden,
                conflict = ControlPlanePutInstanceResponse::Conflict,
                unavailable = ControlPlanePutInstanceResponse::ServiceUnavailable,
            ),
        )

    override suspend fun deleteInstance(name: String, resourceVersion: Long?): ControlPlaneDeleteInstanceResponse =
        deleted(
            outcome = owned(
                name = name,
                verb = ControlPlaneVerb.DELETE,
            ) { _ -> parts().instances.delete(name, resourceVersion) },
            done = ControlPlaneDeleteInstanceResponse.NoContent,
            deletes = Deletes(
                forbidden = ControlPlaneDeleteInstanceResponse::Forbidden,
                notFound = ControlPlaneDeleteInstanceResponse::NotFound,
                conflict = ControlPlaneDeleteInstanceResponse::Conflict,
                unavailable = ControlPlaneDeleteInstanceResponse::ServiceUnavailable,
            ),
        )

    override suspend fun heartbeatInstance(
        name: String,
        body: ControlPlaneSignals?,
    ): ControlPlaneHeartbeatInstanceResponse = got(
        outcome = owned(name = name, verb = ControlPlaneVerb.PUT, isMissingShown = true, isCached = true) { stored ->
            val kept = renewed(stored)
            body?.let { signals -> sampled(stored, signals) }
            val found = parts()
            val locality = found.locality.seenIn(slices = found.sliceCache.snapshot.items, instance = stored.resource)
            kept.map { _ ->
                ControlPlaneHeartbeat(draining = stored.resource.status.draining == true, locality = locality)
            }
        },
        ok = ControlPlaneHeartbeatInstanceResponse::Ok,
        forbidden = ControlPlaneHeartbeatInstanceResponse::Forbidden,
        notFound = ControlPlaneHeartbeatInstanceResponse::NotFound,
        unavailable = ControlPlaneHeartbeatInstanceResponse::ServiceUnavailable,
    )

    override suspend fun drainInstance(name: String): ControlPlaneDrainInstanceResponse = deleted(
        outcome = drained(name),
        done = ControlPlaneDrainInstanceResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDrainInstanceResponse::Forbidden,
            notFound = ControlPlaneDrainInstanceResponse::NotFound,
            conflict = ControlPlaneDrainInstanceResponse::Conflict,
            unavailable = ControlPlaneDrainInstanceResponse::ServiceUnavailable,
        ),
    )

    private suspend fun drained(name: String): Outcome<Unit, ControlPlaneFailure> {
        val found = parts()
        val caller = found.authorizer.callerOf(currentPrincipal()?.id)
        val refusal = found.authorizer.refusalOf(caller, ControlPlaneKind.INSTANCES, ControlPlaneVerb.DRAIN)
        val allowed = caller?.takeIf { refusal == null }
        return allowed?.let { known -> found.drains.order(name = name, by = known.id.text) }
            ?: Outcome.Failure(refusal ?: ControlPlaneFailure.Denied)
    }

    private suspend fun sampled(stored: Stored<ControlPlaneInstance>, signals: ControlPlaneSignals) {
        val found = parts()
        val service = stored.resource.spec.service
        val rolling = runningOf(rollouts = found.rolloutCache.snapshot.items.values, service = service)
        val isReporting = rolling?.let { rollout -> found.sampling.isSampled(stored.resource, rollout.metadata.name) }
        val configs = found.configCache.snapshot.items
        found.refusals.heard(configs = configs, instance = stored.resource, signals = signals)
        val isStaging = configs.values.any { config -> config.service == service && isStaging(config) }
        if (isReporting == true || isStaging) {
            found.signals.put(
                instance = stored.resource.metadata.name,
                lease = stored.lease,
                signals = signals,
            )
        }
    }

    private suspend fun registered(
        name: String,
        instance: ControlPlaneInstance,
    ): Outcome<ControlPlaneInstance, ControlPlaneFailure> {
        val found = parts()
        val caller = found.authorizer.callerOf(currentPrincipal()?.id)
        val isNamed = instance.metadata.name == name &&
            instance.spec.endpoint.instance == name &&
            found.locality.isKnown(instance.spec.zone)
        val held = found.instances.get(name)
        val existing = held.getOrNull()
        val refusal =
            ControlPlaneFailure.Invalid.takeUnless { isNamed }
                ?: refusalOf(caller, instance.spec.service, ControlPlaneVerb.PUT)
                ?: existing?.let { kept -> refusalOf(caller, kept.resource.spec.service, ControlPlaneVerb.PUT) }
                ?: unreadOf(held)
                ?: ControlPlaneFailure.Unavailable.takeIf {
                    existing == null && found.quota.isExhausted(instance.spec.service)
                }
        if (refusal != null) return Outcome.Failure(refusal)
        val isDraining = existing?.run { resource.status.draining }
        val placed = found.locality.placed(instance.copy(status = instance.status.copy(draining = isDraining)))
        return existing?.lease?.let { lease -> found.instances.put(resource = placed, lease = lease) }
            ?: leased(placed)
    }

    private suspend fun leased(instance: ControlPlaneInstance): Outcome<ControlPlaneInstance, ControlPlaneFailure> {
        val found = parts()
        val ttl = instance.ttlSeconds?.seconds ?: found.instanceTtl
        val granted = attempt { found.client.leases.grant(ttl) }
        return granted.then { lease ->
            val written = found.instances.put(resource = instance, lease = lease.id)
            if (written is Outcome.Failure) attempt { found.client.leases.revoke(lease.id) }
            written
        }
    }

    private suspend fun renewed(stored: Stored<ControlPlaneInstance>): Outcome<Unit, ControlPlaneFailure> {
        val lease = stored.lease ?: return Outcome.Failure(ControlPlaneFailure.Missing)
        val kept = attempt { parts().client.leases.keepAliveOnce(lease) }
        return kept.then { _ -> Outcome.Success(Unit) }
    }

    private suspend fun <R> owned(
        name: String,
        verb: ControlPlaneVerb,
        isMissingShown: Boolean = false,
        isCached: Boolean = false,
        block: suspend (Stored<ControlPlaneInstance>) -> Outcome<R, ControlPlaneFailure>,
    ): Outcome<R, ControlPlaneFailure> {
        val found = parts()
        val caller = found.authorizer.callerOf(currentPrincipal()?.id)
        val refusal = found.authorizer.refusalOf(caller, ControlPlaneKind.INSTANCES, verb)
        val cached = found.instanceCache.storedOf(name)?.takeIf { isCached }
        val read = cached?.let { stored -> Outcome.Success(stored) } ?: found.instances.get(name)
        return when (read) {
            is Outcome.Success -> {
                val isOwner = caller?.service == read.value.resource.spec.service
                permitted(refusal.takeUnless { isOwner }) { block(read.value) }
            }

            is Outcome.Failure -> {
                val isTelling = read.failure != ControlPlaneFailure.Unavailable && !isMissingShown
                val hidden = refusal?.takeIf { caller == null || isTelling }
                Outcome.Failure(hidden ?: read.failure)
            }
        }
    }

    private suspend fun <R> permitted(
        refusal: ControlPlaneFailure?,
        block: suspend () -> Outcome<R, ControlPlaneFailure>,
    ): Outcome<R, ControlPlaneFailure> {
        if (refusal != null) return Outcome.Failure(refusal)
        return block()
    }

    private suspend fun refusalOf(caller: Caller?, service: String, verb: ControlPlaneVerb): ControlPlaneFailure? {
        if (caller?.service == service) return null
        return parts().authorizer.refusalOf(caller, ControlPlaneKind.INSTANCES, verb)
    }
}
