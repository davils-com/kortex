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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.kortex.addon.authguard.api.model.AgentsSubjectKind

internal class Subject(val tenant: String, val kind: AgentsSubjectKind, val id: String) {
    val key: String get() = "$tenant ${kind.value}:$id"

    companion object {
        private const val PEER: String = "spiffe://"

        fun of(tenant: String, id: String, isUser: Boolean): Subject {
            val kind = AgentsSubjectKind.USER.takeIf { isUser }
                ?: AgentsSubjectKind.SERVICE.takeIf { id.startsWith(PEER) }
                ?: AgentsSubjectKind.CLIENT
            return Subject(tenant = tenant, kind = kind, id = id)
        }
    }
}
