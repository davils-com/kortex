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
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.internal.administration.Tightening
import com.davils.kortex.addon.authservice.internal.key.SigningKeys
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.krypt.core.SecretText
import kotlin.time.Clock

internal class Desks(
    private val directory: TenantDirectory,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val keys: SigningKeys,
    private val alarm: (String) -> Unit,
    private val codes: Map<String, SecretText> = emptyMap(),
    private val rulesOf: (Tenant) -> Rulings,
) {
    val clock: Clock get() = tools.clock

    suspend fun open(slug: String): Outcome<Desk, Refusal> {
        val found = directory.find(slug).mapFailure { Refusal.unavailable }
        return found.flatMap { tenant ->
            val desk = tenant?.let { known ->
                val limits = Tightening(rulesOf(known))
                Desk(
                    tenant = known,
                    rules = limits.apply(known.settings),
                    database = database,
                    tools = tools,
                    keys = keys,
                    alarm = alarm,
                    code = codes[known.slug],
                    limits = limits,
                )
            }
            desk?.let { opened -> Outcome.Success(opened) } ?: Outcome.Failure(Refusal.unknown)
        }
    }
}
