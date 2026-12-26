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
import com.davils.kortex.addon.authservice.api.admin.model.AdminUnit
import com.davils.kortex.addon.authservice.api.admin.model.AdminUnitChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminUnitList
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListUnitsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminPutUnitResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRemoveUnitResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminUnitService
import com.davils.kortex.addon.authservice.internal.permission.OrganizationUnit

internal class UnitApi : AdminUnitService {
    private val listUnitsAnswers: AdminAnswers<AdminListUnitsResponse> = AdminAnswers(
        invalid = AdminListUnitsResponse::BadRequest,
        forbidden = AdminListUnitsResponse::Forbidden,
        missing = AdminListUnitsResponse::NotFound,
        unavailable = AdminListUnitsResponse::ServiceUnavailable,
    )

    private val putUnitAnswers: AdminAnswers<AdminPutUnitResponse> = AdminAnswers(
        invalid = AdminPutUnitResponse::BadRequest,
        forbidden = AdminPutUnitResponse::Forbidden,
        missing = AdminPutUnitResponse::NotFound,
        unavailable = AdminPutUnitResponse::ServiceUnavailable,
        conflict = AdminPutUnitResponse::Conflict,
    )

    private val removeUnitAnswers: AdminAnswers<AdminRemoveUnitResponse> = AdminAnswers(
        invalid = AdminRemoveUnitResponse::BadRequest,
        forbidden = AdminRemoveUnitResponse::Forbidden,
        missing = AdminRemoveUnitResponse::NotFound,
        unavailable = AdminRemoveUnitResponse::ServiceUnavailable,
        conflict = AdminRemoveUnitResponse::Conflict,
    )

    override suspend fun listUnits(tenant: String): AdminListUnitsResponse = listUnitsAnswers.answer { call ->
        call.admin.reading.units(call.operator).map { units ->
            val told = units.map { unit -> AdminUnit(id = unit.id, parent = unit.parent, name = unit.name) }
            AdminListUnitsResponse.Ok(AdminUnitList(told))
        }
    }

    override suspend fun putUnit(tenant: String, unit: String, body: AdminUnitChange): AdminPutUnitResponse =
        putUnitAnswers.answer { call ->
            val wanted = OrganizationUnit(id = unit, parent = body.parent, name = body.name)
            val put = call.admin.units.put(call.operator, wanted)
            put.map { AdminPutUnitResponse.NoContent }
        }

    override suspend fun removeUnit(tenant: String, unit: String): AdminRemoveUnitResponse =
        removeUnitAnswers.answer { call ->
            val removed = call.admin.units.remove(call.operator, unit)
            removed.map { AdminRemoveUnitResponse.NoContent }
        }
}
