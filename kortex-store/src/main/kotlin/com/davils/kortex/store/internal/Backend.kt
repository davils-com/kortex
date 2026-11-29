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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.StoreFailure
import kotlin.time.Duration

internal interface Backend : StoreClient {
    val isOpen: Boolean

    suspend fun grantOwned(ttl: Duration, owner: String?): Outcome<Lease, StoreFailure>

    suspend fun ownerOf(lease: LeaseId): String?

    suspend fun expire(): Int

    suspend fun close()
}
