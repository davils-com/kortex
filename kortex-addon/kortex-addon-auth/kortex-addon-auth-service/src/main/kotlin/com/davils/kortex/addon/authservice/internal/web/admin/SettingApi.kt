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
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.api.admin.model.AdminRegistrationMode
import com.davils.kortex.addon.authservice.api.admin.model.AdminSettings
import com.davils.kortex.addon.authservice.api.admin.operation.AdminChangeSettingsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminDescribeSettingsResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminSettingService
import com.davils.kortex.addon.authservice.internal.tenant.StoredSettings
import com.davils.kortex.addon.authservice.internal.tenant.TenantSettings

internal class SettingApi : AdminSettingService {
    private val describeSettingsAnswers: AdminAnswers<AdminDescribeSettingsResponse> = AdminAnswers(
        invalid = AdminDescribeSettingsResponse::BadRequest,
        forbidden = AdminDescribeSettingsResponse::Forbidden,
        missing = AdminDescribeSettingsResponse::NotFound,
        unavailable = AdminDescribeSettingsResponse::ServiceUnavailable,
    )

    private val changeSettingsAnswers: AdminAnswers<AdminChangeSettingsResponse> = AdminAnswers(
        invalid = AdminChangeSettingsResponse::BadRequest,
        forbidden = AdminChangeSettingsResponse::Forbidden,
        missing = AdminChangeSettingsResponse::NotFound,
        unavailable = AdminChangeSettingsResponse::ServiceUnavailable,
        conflict = AdminChangeSettingsResponse::Conflict,
    )

    override suspend fun describeSettings(tenant: String): AdminDescribeSettingsResponse =
        describeSettingsAnswers.answer { call ->
            val read = call.desk.settings.read(call.operator)
            read.map { found -> AdminDescribeSettingsResponse.Ok(toldOf(found)) }
        }

    override suspend fun changeSettings(tenant: String, body: AdminSettings): AdminChangeSettingsResponse =
        changeSettingsAnswers.answer { call ->
            val wanted = TenantSettings(
                registration = RegistrationMode.entries.find { mode -> nameOf(mode) == body.registration?.value },
                isSecondFactorRequired = body.isSecondFactorRequired,
                minimumLength = body.minimumLength,
                idleMinutes = body.idleMinutes,
                longestMinutes = body.longestMinutes,
                proofMinutes = body.proofMinutes,
            )
            val changed = call.desk.settings.put(operator = call.operator, base = body.revision, settings = wanted)
            changed.map { found -> AdminChangeSettingsResponse.Ok(toldOf(found)) }
        }

    private fun toldOf(stored: StoredSettings): AdminSettings = AdminSettings(
        revision = stored.revision,
        registration = stored.settings.registration?.let { mode -> AdminRegistrationMode(nameOf(mode)) },
        isSecondFactorRequired = stored.settings.isSecondFactorRequired,
        minimumLength = stored.settings.minimumLength,
        idleMinutes = stored.settings.idleMinutes,
        longestMinutes = stored.settings.longestMinutes,
        proofMinutes = stored.settings.proofMinutes,
    )
}
