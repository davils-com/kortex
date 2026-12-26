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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.api.admin.model.AdminErrorCode
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import kotlin.uuid.Uuid

internal const val AFTER: String = "after"
private const val WEAK: String = "weakLogin"

internal fun codeOf(problem: PermissionProblem): AdminErrorCode =
    AdminErrorCode(WEAK.takeIf { problem == PermissionProblem.Weak } ?: nameOf(problem))

internal fun nameOf(entry: Enum<*>): String = entry.name.take(1).lowercase() + entry.name.drop(1)

internal suspend fun <T> named(
    id: String,
    block: suspend (Uuid) -> Outcome<T, PermissionRefusal>,
): Outcome<T, PermissionRefusal> = Uuid.parseOrNull(id)?.let { found -> block(found) }
    ?: Outcome.Failure(PermissionRefusal(PermissionProblem.Unknown))

internal suspend fun <T> asked(
    name: String,
    id: String?,
    block: suspend (Uuid?) -> Outcome<T, PermissionRefusal>,
): Outcome<T, PermissionRefusal> {
    val found = id?.let(Uuid::parseOrNull)
    val isUnread = id != null && found == null
    if (isUnread) return Outcome.Failure(PermissionRefusal(PermissionProblem.Invalid, listOf(name)))
    return block(found)
}

internal fun <T> List<T>.nextOf(limit: Int, id: (T) -> Uuid): String? =
    takeIf { page -> page.size == limit }?.let { page -> "${id(page.last())}" }
