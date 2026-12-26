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

package com.davils.kortex.addon.authservice.internal.tenant

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import kotlin.uuid.Uuid

private const val PAGE: Int = 100

internal class TenantWalk(private val database: TenantDatabase) {
    suspend fun each(block: suspend (Uuid) -> Boolean): Boolean {
        var page = after(null)
        var isDone = page != null
        while (!page.isNullOrEmpty()) {
            page.forEach { tenant -> isDone = block(tenant) && isDone }
            page = after(page.last())
            isDone = isDone && page != null
        }
        return isDone
    }

    private suspend fun after(last: Uuid?): List<Uuid>? {
        val page = database.across { Tenants(this).page(after = last, limit = PAGE) }
        return page.getOrNull()
    }
}
