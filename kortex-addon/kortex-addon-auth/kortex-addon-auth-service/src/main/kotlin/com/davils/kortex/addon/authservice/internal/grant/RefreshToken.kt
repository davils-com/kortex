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

package com.davils.kortex.addon.authservice.internal.grant

import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

private const val ID_LENGTH: Int = 32

internal class RefreshToken(val grant: Uuid, val secret: SecretText) {
    fun written(): SecretText = secret.reveal { text -> SecretText.of(grant.toHexString() + text.concatToString()) }

    companion object {
        fun parseOrNull(text: String): RefreshToken? {
            val grant = text.takeIf { found -> found.length > ID_LENGTH }?.take(ID_LENGTH)
            val id = grant?.let(Uuid::parseHexOrNull) ?: return null
            return RefreshToken(id, SecretText.of(text.drop(ID_LENGTH)))
        }
    }
}
