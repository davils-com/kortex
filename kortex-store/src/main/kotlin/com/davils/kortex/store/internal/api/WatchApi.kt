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

package com.davils.kortex.store.internal.api

import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.api.model.StoreRangeKind
import com.davils.kortex.store.api.operation.StoreWatchResponse
import com.davils.kortex.store.api.server.StoreWatchService
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal class WatchApi(private val callers: Callers) : StoreWatchService {
    override suspend fun watch(
        kind: StoreRangeKind,
        key: String?,
        end: String?,
        startRevision: Long?,
        previous: Boolean?,
    ): StoreWatchResponse {
        val range = rangeOf(kind = kind, key = key, end = end) ?: return StoreWatchResponse.BadRequest(invalidRequest)
        val client = callers.clientOrNull()
        val refused = flowOf(WatchEvent.Cancelled(StoreFailure.PermissionDenied))
        val events = client?.watch(range, startRevision?.let(::Revision), previous == true) ?: refused
        return StoreWatchResponse.Ok(events.map(::eventOf))
    }
}
