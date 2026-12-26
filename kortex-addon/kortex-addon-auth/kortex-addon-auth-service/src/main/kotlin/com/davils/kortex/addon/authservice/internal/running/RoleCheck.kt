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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement

internal object RoleCheck {
    suspend fun check(database: TenantDatabase) {
        val asked = statement("select rolsuper or rolbypassrls as unbound from pg_roles where rolname = current_user")
        val found = database.across { single(asked) { row -> row["unbound", SqlType.Bool] }.bind() }
        val isBound = found is Outcome.Success && found.value == false
        if (isBound) return
        val reason = "The role of the service is a superuser, bypasses row security or cannot be read"
        throw StartRefusedException("$reason, so that nothing would separate the tenants")
    }
}
