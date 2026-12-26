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

package com.davils.kortex.addon.authservice.internal.authorization

internal object Prompts {
    const val NONE: String = "none"
    const val LOGIN: String = "login"
    const val CONSENT: String = "consent"
    private const val SELECT: String = "select_account"
    val known: Set<String> = setOf(NONE, LOGIN, CONSENT, SELECT)

    fun areValid(prompts: Set<String>): Boolean {
        val isAlone = NONE !in prompts || prompts.size == 1
        return isAlone && known.containsAll(prompts)
    }
}
