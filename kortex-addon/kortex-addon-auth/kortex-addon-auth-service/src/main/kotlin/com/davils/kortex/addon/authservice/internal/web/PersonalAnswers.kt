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

import com.davils.kortex.addon.authservice.api.model.AuthActivity
import com.davils.kortex.addon.authservice.api.model.AuthApplication
import com.davils.kortex.addon.authservice.api.model.AuthHeldRole
import com.davils.kortex.addon.authservice.api.model.AuthIdentifier
import com.davils.kortex.addon.authservice.api.model.AuthPasskey
import com.davils.kortex.addon.authservice.api.model.AuthTotp
import com.davils.kortex.addon.authservice.api.model.AuthUser
import com.davils.kortex.addon.authservice.internal.account.Profile
import com.davils.kortex.addon.authservice.internal.audit.AuditRecord
import com.davils.kortex.addon.authservice.internal.authorization.Application
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.session.Session

internal object PersonalAnswers {
    fun user(session: Session, profile: Profile): AuthUser = AuthUser(
        id = "${session.account}",
        identifiers = profile.identifiers.map { found ->
            AuthIdentifier(kind = Wire.identifierKind(found.kind), value = found.value, isVerified = found.isVerified)
        },
        fields = profile.fields,
        totps = profile.authenticators.map { found ->
            AuthTotp(id = "${found.id}", label = found.label, createdAt = found.createdAt)
        },
        passkeys = profile.passkeys.map { found ->
            AuthPasskey(
                id = Wire.text(found.credential),
                label = found.label,
                createdAt = found.createdAt,
                usedAt = found.usedAt,
                isBackedUp = found.isBackedUp,
            )
        },
        recoveryCodes = profile.recoveryCodes,
        session = SessionAnswers.of(session = session, current = session.id),
    )

    fun application(found: Application): AuthApplication =
        AuthApplication(id = found.id, name = found.name, scopes = found.scopes, since = found.since)

    fun role(held: Assignment): AuthHeldRole =
        AuthHeldRole(role = held.grant.role, reason = held.reason, since = held.at, until = held.grant.end)

    fun activity(record: AuditRecord): AuthActivity = AuthActivity(
        at = record.at,
        action = record.entry.action,
        outcome = record.entry.outcome,
        network = record.entry.network,
    )
}
