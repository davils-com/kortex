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

package com.davils.kortex.agent.internal

import com.davils.kapi.runtime.client.call.CallFailure

internal class Paging<A : Any, T>(
    private val nameOf: (T) -> String,
    private val pageOf: (A) -> Page<T>?,
    private val failureOf: (A) -> CallFailure?,
    private val maxItems: Int = MAX_ITEMS,
    private val ask: suspend (Int, String?) -> A,
) {
    suspend fun read(): Read<T> {
        val items = linkedMapOf<String, T>()
        var answer = ask(PAGE_ITEMS, null)
        val first = pageOf(answer)
        var page = first
        while (page != null) {
            page.items.associateByTo(items, nameOf)
            val token = page.next?.takeIf { items.size <= maxItems } ?: break
            answer = ask(PAGE_ITEMS, token)
            page = pageOf(answer)
        }
        val refusal = refusalOf(answer).takeIf { page == null } ?: TOO_MANY.takeIf { items.size > maxItems }
        val listing = first?.let { found -> Listing(items = items.toMap(), version = found.version) }
        return refusal?.let(::Unread) ?: listing ?: Unread(refusalOf(answer))
    }

    private fun refusalOf(answer: A): String = failureOf(answer)?.toString() ?: answer::class.simpleName ?: UNKNOWN

    companion object {
        const val PAGE_ITEMS: Int = 500
        const val MAX_ITEMS: Int = 100_000
        private const val TOO_MANY: String = "TooMany"
        private const val UNKNOWN: String = "Unknown"
    }
}
