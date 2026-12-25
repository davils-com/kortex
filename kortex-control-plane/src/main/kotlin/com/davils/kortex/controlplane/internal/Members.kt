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

package com.davils.kortex.controlplane.internal

import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain

internal fun areMembers(ids: Collection<String>, domain: TrustDomain?): Boolean = ids.all { text ->
    val id = SpiffeId.parse(text).getOrNull()
    id != null && (domain == null || id.memberOf(domain))
}
