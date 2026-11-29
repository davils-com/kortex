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

import com.davils.kortex.store.StoreFailure

internal enum class Refusal {
    Invalid,
    Denied,
    Missing,
    Conflict,
    Unavailable,
    Full,
}

internal fun refusalOf(failure: StoreFailure): Refusal = when (failure) {
    StoreFailure.DuplicateKey, StoreFailure.InvalidTtl, is StoreFailure.TooLarge -> Refusal.Invalid
    StoreFailure.PermissionDenied -> Refusal.Denied
    is StoreFailure.LeaseNotFound -> Refusal.Missing
    is StoreFailure.Compacted, is StoreFailure.FutureRevision -> Refusal.Conflict
    is StoreFailure.TooManyLeases, is StoreFailure.TooManyWatchers -> Refusal.Unavailable
    StoreFailure.WatchOverflowed, StoreFailure.Closed -> Refusal.Unavailable
    StoreFailure.Unavailable, StoreFailure.Indeterminate -> Refusal.Unavailable
    is StoreFailure.QuotaExceeded -> Refusal.Full
}
