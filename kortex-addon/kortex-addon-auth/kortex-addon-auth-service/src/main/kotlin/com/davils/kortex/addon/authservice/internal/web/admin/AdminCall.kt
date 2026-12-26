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

import com.davils.kore.core.principal.requirePrincipal
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.web.AccessAuthorizer
import com.davils.kortex.addon.authservice.internal.web.Desk
import com.davils.kortex.addon.authservice.internal.web.Visit

internal class AdminCall(val desk: Desk, val operator: Operator) {
    val admin: AdminDesk get() = desk.admin

    companion object {
        suspend fun of(visit: Visit, desk: Desk): AdminCall {
            val network = visit.origin.network
            val told = AccessAuthorizer.operatorOf(requirePrincipal(), network)
            return AdminCall(desk = desk, operator = told ?: Operator.of(visit.session(), network))
        }
    }
}
