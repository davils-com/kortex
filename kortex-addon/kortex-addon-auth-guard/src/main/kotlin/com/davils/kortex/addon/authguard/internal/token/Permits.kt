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

package com.davils.kortex.addon.authguard.internal.token

internal object Permits {
    const val EVERYTHING: String = "permissions"

    fun missing(scopes: Set<String>, demanded: Set<String>): Set<String> =
        demanded.filterNotTo(LinkedHashSet()) { permission -> covers(scopes, permission) }

    private fun covers(scopes: Set<String>, permission: String): Boolean {
        val isNamed = EVERYTHING in scopes || permission in scopes
        return isNamed || scopes.any { scope -> permission.startsWith("$scope.") }
    }
}
