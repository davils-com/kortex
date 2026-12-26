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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.session.Session
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class Operator(
    val account: Uuid,
    val assurance: Assurance,
    val authenticatedAt: Instant,
    val network: String?,
) {
    val subject: Subject = Subject(SubjectKind.User, "$account")

    companion object {
        fun of(session: Session, network: String?): Operator = Operator(
            account = session.account,
            assurance = session.assurance,
            authenticatedAt = session.authenticatedAt,
            network = network,
        )
    }
}
