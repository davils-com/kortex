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

package com.davils.kortex.addon.authguard.internal.tenant

import com.davils.krypt.jose.JoseKey
import com.davils.krypt.jose.jws.JwsAlgorithm

internal class TenantKeys(
    val name: String,
    val issuer: String,
    val keys: List<JoseKey>,
    val algorithms: Set<JwsAlgorithm>,
) {
    private val ids: Set<String?> = keys.map(JoseKey::keyId).toSet()

    fun holds(keyIds: List<String?>): Boolean = ids.containsAll(keyIds)

    override fun toString(): String = "TenantKeys($name, ${keys.size})"
}
