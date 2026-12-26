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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.krypt.keyset.KeyPurpose
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

internal class SigningRules(
    val algorithm: TokenAlgorithm = TokenAlgorithm.Es384,
    val age: Duration = 90.days,
    val lead: Duration = 1.hours,
    val overlap: Duration = 2.hours,
) {
    val purpose: KeyPurpose.Signing = KeyPurpose.Signing(algorithm.type)
}
