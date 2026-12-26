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

package com.davils.kortex.addon.authguard.internal.token

import com.davils.kore.core.principal.Principal
import com.davils.kortex.addon.authguard.internal.tenant.TenantKeys
import kotlin.time.Instant

internal class CheckedToken(
    val keys: TenantKeys,
    val subject: String,
    val clients: Set<String>,
    val session: String?,
    val grant: String?,
    val scopes: Set<String>,
    val issuedAt: Instant,
    val expiresAt: Instant,
    val principal: Principal,
) {
    val tenant: String get() = keys.name

    override fun toString(): String = "CheckedToken($tenant, $scopes)"
}
