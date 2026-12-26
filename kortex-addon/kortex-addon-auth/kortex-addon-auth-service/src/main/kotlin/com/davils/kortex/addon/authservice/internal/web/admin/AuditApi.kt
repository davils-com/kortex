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

package com.davils.kortex.addon.authservice.internal.web.admin

import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.api.admin.model.AdminAuditEntry
import com.davils.kortex.addon.authservice.api.admin.model.AdminAuditPage
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListAuditResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminAuditService
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.audit.AuditRecord
import kotlin.time.Instant

internal class AuditApi : AdminAuditService {
    private val listAuditAnswers: AdminAnswers<AdminListAuditResponse> = AdminAnswers(
        invalid = AdminListAuditResponse::BadRequest,
        forbidden = AdminListAuditResponse::Forbidden,
        missing = AdminListAuditResponse::NotFound,
        unavailable = AdminListAuditResponse::ServiceUnavailable,
    )

    override suspend fun listAudit(
        tenant: String,
        user: String?,
        action: String?,
        from: Instant?,
        before: Instant?,
        beforeId: String?,
        limit: Int?,
    ): AdminListAuditResponse = listAuditAnswers.answer { call ->
        val listed = asked(name = "user", id = user) { account ->
            asked(name = "beforeId", id = beforeId) { last ->
                val filter = AuditFilter(
                    account = account,
                    action = action,
                    from = from,
                    before = before,
                    beforeId = last,
                    limit = limit ?: AuditFilter.DEFAULT_LIMIT,
                )
                call.admin.reading.audit(call.operator, filter)
            }
        }
        listed.map { records -> AdminListAuditResponse.Ok(AdminAuditPage(records.map(::toldOf))) }
    }

    private fun toldOf(record: AuditRecord): AdminAuditEntry = AdminAuditEntry(
        id = "${record.id}",
        at = record.at,
        action = record.entry.action,
        outcome = record.entry.outcome,
        user = record.entry.account?.toString(),
        network = record.entry.network,
        details = record.entry.details,
    )
}
