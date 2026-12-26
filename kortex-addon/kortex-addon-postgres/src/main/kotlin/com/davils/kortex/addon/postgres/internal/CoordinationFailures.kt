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

package com.davils.kortex.addon.postgres.internal

import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kostgres.core.failure.Condition
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.failure.FailureClass

private val denied: Set<Condition> =
    setOf(Condition.InsufficientPrivilege, Condition.InvalidAuthorization, Condition.InvalidPassword)

internal fun coordinationFailureOf(failure: DatabaseFailure): CoordinationFailure {
    val isDenied = failure is DatabaseFailure.Server && failure.condition in denied
    val isUnknown = failure.classification == FailureClass.Uncertain
    val known = CoordinationFailure.Denied.takeIf { isDenied }
    val unknown = CoordinationFailure.Indeterminate.takeIf { isUnknown }
    return known ?: unknown ?: CoordinationFailure.Unavailable
}
