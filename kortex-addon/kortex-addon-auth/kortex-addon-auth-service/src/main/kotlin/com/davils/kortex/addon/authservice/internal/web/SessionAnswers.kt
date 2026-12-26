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

import com.davils.kortex.addon.authservice.api.model.AuthSession
import com.davils.kortex.addon.authservice.internal.session.ListedSession
import com.davils.kortex.addon.authservice.internal.session.Session
import kotlin.uuid.Uuid

internal object SessionAnswers {
    fun of(session: Session, current: Uuid, listed: ListedSession? = null): AuthSession = AuthSession(
        id = "${session.id}",
        assurance = Wire.assurance(session.assurance),
        methods = session.methods.map(Wire::method),
        authenticatedAt = session.authenticatedAt,
        expiresAt = session.expiresAt,
        seenAt = listed?.seenAt,
        device = listed?.device,
        isCurrent = session.id == current,
    )
}
