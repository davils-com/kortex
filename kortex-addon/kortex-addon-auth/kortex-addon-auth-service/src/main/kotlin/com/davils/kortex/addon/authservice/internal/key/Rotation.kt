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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.TenantWalk
import kotlin.uuid.Uuid

internal class Rotation(
    private val database: TenantDatabase,
    private val keys: SigningKeys,
    private val report: (Uuid) -> Unit,
) {
    suspend fun rotate(): Boolean = TenantWalk(database).each { tenant ->
        val rotated = keys.rotate(tenant)
        if (rotated.getOrNull() == true) report(tenant)
        rotated is Outcome.Success
    }
}
