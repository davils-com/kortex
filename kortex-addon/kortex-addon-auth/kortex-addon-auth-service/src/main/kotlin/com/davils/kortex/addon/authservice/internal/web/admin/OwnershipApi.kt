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
import com.davils.kortex.addon.authservice.api.admin.model.AdminOwnershipClaim
import com.davils.kortex.addon.authservice.api.admin.operation.AdminTakeOwnershipResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminOwnershipService
import com.davils.krypt.core.SecretText

internal class OwnershipApi : AdminOwnershipService {
    private val takeOwnershipAnswers: AdminAnswers<AdminTakeOwnershipResponse> = AdminAnswers(
        invalid = AdminTakeOwnershipResponse::BadRequest,
        forbidden = AdminTakeOwnershipResponse::Forbidden,
        missing = AdminTakeOwnershipResponse::NotFound,
        unavailable = AdminTakeOwnershipResponse::ServiceUnavailable,
    )

    override suspend fun takeOwnership(tenant: String, body: AdminOwnershipClaim): AdminTakeOwnershipResponse =
        takeOwnershipAnswers.answer { call ->
            val taken = call.desk.ownership.claim(call.operator, SecretText.of(body.code))
            taken.map { AdminTakeOwnershipResponse.NoContent }
        }
}
