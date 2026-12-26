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

package com.davils.kortex.addon.authservice.internal.token

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.account.ListedIdentifier
import com.davils.kortex.addon.authservice.internal.account.Profile
import com.davils.kortex.addon.authservice.internal.account.Profiles
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.Uuid

internal class SubjectDesk(
    private val tenant: Uuid,
    private val profiles: Profiles,
    fields: List<RegistrationField>,
) {
    private val claimed: Set<String> = fields.mapNotNullTo(LinkedHashSet()) { field ->
        field.name.takeIf { field.isClaim }
    }

    suspend fun describe(caller: Caller): Outcome<Map<String, JsonElement>, OAuthFault> {
        val loaded = profiles.load(tenant = tenant, account = caller.account)
        return loaded.mapFailure { OAuthFault.unavailable }.map { profile -> claimsOf(caller, profile) }
    }

    private fun claimsOf(caller: Caller, profile: Profile): Map<String, JsonElement> {
        val names = profile.identifiers.filter { found -> found.kind == IdentifierKind.Username }
        val username = names.firstOrNull()?.let { found -> Claims.USERNAME to JsonPrimitive(found.value) }
        val fields = profile.fields.filterKeys { name -> name in claimed }
        val emails = addressOf(profile = profile, kind = IdentifierKind.Email, claim = Claims.EMAIL)
        val phones = addressOf(profile = profile, kind = IdentifierKind.Phone, claim = Claims.PHONE)
        val scoped = mapOf(
            Scopes.PROFILE to fields + listOfNotNull(username),
            Scopes.EMAIL to emails,
            Scopes.PHONE to phones,
        )
        val told = scoped.filterKeys { scope -> scope in caller.scopes }.values.flatMap { claims -> claims.toList() }
        return told.toMap() + (Claims.SUBJECT to JsonPrimitive("${caller.account}"))
    }

    private fun addressOf(profile: Profile, kind: IdentifierKind, claim: String): Map<String, JsonElement> {
        val addresses = profile.identifiers.filter { found -> found.kind == kind }
        val best = addresses.firstOrNull(ListedIdentifier::isVerified) ?: addresses.firstOrNull()
        val told = best?.let { found ->
            mapOf(claim to JsonPrimitive(found.value), "${claim}_verified" to JsonPrimitive(found.isVerified))
        }
        return told.orEmpty()
    }
}
