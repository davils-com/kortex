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

package com.davils.kortex.addon.authguard.fixture

import com.davils.kore.core.principal.principal
import com.davils.kortex.addon.authguard.api.model.AgentsChange
import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.internal.tenant.TenantKeys
import com.davils.kortex.addon.authguard.internal.token.CheckedToken
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal object Tokens {
    val start: Instant = Instant.fromEpochSeconds(1_800_000_000)
    private val keys: TenantKeys = TenantKeys(
        name = "acme",
        issuer = "https://example.org/auth/acme",
        keys = emptyList(),
        algorithms = emptySet(),
    )

    fun token(at: Instant = start): CheckedToken = CheckedToken(
        keys = keys,
        subject = "ada",
        clients = setOf("shop", "orders"),
        session = "s-1",
        grant = "g-1",
        scopes = emptySet(),
        issuedAt = at,
        expiresAt = at + 5.minutes,
        principal = principal("ada") { },
    )

    fun change(kind: String, subject: String, at: Instant = start, tenant: String = "acme"): AgentsChange =
        AgentsChange(tenant = tenant, kind = kind, subject = subject, at = at, until = at + 7.minutes)

    fun page(
        vararg changes: AgentsChange,
        position: String = "1",
        isWhole: Boolean = false,
        next: String? = null,
    ): AgentsChangeList = AgentsChangeList(
        position = position,
        page = next,
        isWhole = isWhole,
        address = "https://example.org/auth",
        changes = changes.toList(),
    )
}
