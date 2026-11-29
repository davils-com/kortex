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

package com.davils.kortex.store.internal.api.fixture

import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.api.model.StoreKeyRange
import com.davils.kortex.store.api.model.StoreRangeKind
import kotlin.io.encoding.Base64

internal const val PRINCIPAL: String = "spiffe://kortex.test/service/orders"

internal val failures: List<StoreFailure> = listOf(
    StoreFailure.Compacted(Revision.FIRST),
    StoreFailure.FutureRevision(Revision.FIRST),
    StoreFailure.DuplicateKey,
    StoreFailure.LeaseNotFound(LeaseId(1L)),
    StoreFailure.InvalidTtl,
    StoreFailure.TooManyLeases(1),
    StoreFailure.QuotaExceeded(used = 1L, quota = 1L),
    StoreFailure.PermissionDenied,
    StoreFailure.WatchOverflowed,
    StoreFailure.TooManyWatchers(1),
    StoreFailure.Closed,
    StoreFailure.Unavailable,
    StoreFailure.Indeterminate,
    StoreFailure.TooLarge(1L),
)

internal fun encoded(text: String): String = Base64.Default.encode(text.encodeToByteArray())

internal fun wireRangeOf(kind: StoreRangeKind, key: String? = null, end: String? = null): StoreKeyRange =
    StoreKeyRange(kind = kind, key = key?.let(::encoded), end = end?.let(::encoded))
