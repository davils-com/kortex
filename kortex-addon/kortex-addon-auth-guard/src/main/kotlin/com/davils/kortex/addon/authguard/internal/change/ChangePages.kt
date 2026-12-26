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

package com.davils.kortex.addon.authguard.internal.change

import com.davils.kortex.addon.authguard.api.client.AgentsChangeClient
import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResult

internal class ChangePages(private val client: AgentsChangeClient) {
    suspend fun since(position: String?): List<AgentsChangeList>? {
        val pages = mutableListOf<AgentsChangeList>()
        var read = pageOf(position, page = null)
        while (read != null) {
            pages += read
            val next = read.page ?: return pages
            read = pageOf(position, next)
        }
        return null
    }

    private suspend fun pageOf(position: String?, page: String?): AgentsChangeList? {
        val answer = client.listChanges(after = position, page = page)
        return (answer as? AgentsListChangesResult.Ok)?.body
    }
}
