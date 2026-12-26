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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authguard.api.model.AgentsChange
import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.api.model.AgentsError
import com.davils.kortex.addon.authguard.api.model.AgentsErrorCode
import com.davils.kortex.addon.authguard.api.model.AgentsTenant
import com.davils.kortex.addon.authguard.api.model.AgentsToken
import com.davils.kortex.addon.authguard.api.model.AgentsTokenRequest
import com.davils.kortex.addon.authguard.api.operation.AgentsDescribeTenantResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsIssueAgentTokenResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResponse
import com.davils.kortex.addon.authguard.api.server.AgentsChangeService
import com.davils.kortex.addon.authguard.api.server.AgentsTenantService
import com.davils.kortex.addon.authguard.api.server.AgentsTokenService
import com.davils.kortex.addon.authservice.internal.agent.AgentDesk
import com.davils.kortex.addon.authservice.internal.agent.Change
import com.davils.kortex.addon.authservice.internal.agent.ChangeLog
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.network.server.currentPeer
import kotlin.time.Duration

internal class AgentApi(
    private val opened: suspend () -> AgentDesk,
) : AgentsChangeService, AgentsTenantService, AgentsTokenService {
    override suspend fun listChanges(after: String?, page: String?): AgentsListChangesResponse {
        val desk = opened()
        val validity = AgentDesk.validityOf(desk.rules)
        val read = desk.changes.since(after = after?.toULongOrNull(), page = page)
        val listed = read.map { found ->
            AgentsChangeList(
                position = "${found.position}",
                page = found.next,
                isWhole = found.isWhole,
                address = desk.rules.address,
                changes = found.changes.map { change -> changeOf(change, validity) },
            )
        }
        return when (listed) {
            is Outcome.Success -> AgentsListChangesResponse.Ok(listed.value)
            is Outcome.Failure -> AgentsListChangesResponse.ServiceUnavailable(unavailable)
        }
    }

    override suspend fun describeTenant(tenant: String): AgentsDescribeTenantResponse {
        val desk = opened()
        val described = desk.desks.open(tenant).flatMap { found ->
            val published = found.published().mapFailure { Refusal.unavailable }
            published.map { keys ->
                AgentsTenant(name = tenant, issuer = desk.rules.issuerOf(found.tenant), keys = keys)
            }
        }
        return when (described) {
            is Outcome.Success -> {
                AgentsDescribeTenantResponse.Ok(described.value)
            }

            is Outcome.Failure -> {
                AgentsDescribeTenantResponse.NotFound(unknown).takeIf { isMissing(described.failure) }
                    ?: AgentsDescribeTenantResponse.ServiceUnavailable(unavailable)
            }
        }
    }

    override suspend fun issueAgentToken(tenant: String, body: AgentsTokenRequest): AgentsIssueAgentTokenResponse {
        val desk = opened()
        val actor = desk.actorOf(currentPeer()?.id) ?: return AgentsIssueAgentTokenResponse.Forbidden(refused)
        val opened = desk.desks.open(tenant).mapFailure(::answerOf)
        val given = opened.flatMap { found ->
            val issued = found.tokens().flatMap { tokens ->
                tokens.act(actor = actor, token = body.subjectToken, audience = body.audience)
            }
            issued.mapFailure(::answerOf)
        }
        return when (given) {
            is Outcome.Success -> {
                val answer = given.value
                val token = AgentsToken(token = answer.access, lifetime = answer.lifetime.inWholeSeconds)
                AgentsIssueAgentTokenResponse.Ok(token)
            }

            is Outcome.Failure -> {
                given.failure
            }
        }
    }

    private fun changeOf(change: Change, validity: Duration): AgentsChange = AgentsChange(
        tenant = change.tenant,
        kind = change.kind,
        subject = change.subject,
        at = change.at,
        until = (change.at + validity).takeIf { change.kind in ChangeLog.ends },
    )

    private fun isMissing(refusal: Refusal): Boolean = refusal.kind == RefusalKind.Missing

    private fun answerOf(refusal: Refusal): AgentsIssueAgentTokenResponse =
        AgentsIssueAgentTokenResponse.NotFound(unknown).takeIf { isMissing(refusal) }
            ?: AgentsIssueAgentTokenResponse.ServiceUnavailable(unavailable)

    private fun answerOf(fault: OAuthFault): AgentsIssueAgentTokenResponse =
        AgentsIssueAgentTokenResponse.ServiceUnavailable(unavailable).takeIf { fault === OAuthFault.unavailable }
            ?: AgentsIssueAgentTokenResponse.Forbidden(refused)

    private companion object {
        private val unknown: AgentsError = AgentsError(AgentsErrorCode.UNKNOWN)
        private val refused: AgentsError = AgentsError(AgentsErrorCode.REFUSED)
        private val unavailable: AgentsError = AgentsError(AgentsErrorCode.UNAVAILABLE)
    }
}
