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

package com.davils.kortex.addon.config.internal

import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.store.FILE_SCHEME
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.Materials

internal class MaterialSecrets(private val materials: Materials) : SecretResolver {
    override val scheme: String get() = FILE_SCHEME

    override suspend fun resolve(locator: String): SecretResolution {
        val text = materials.secret(locator).getOrNull() ?: return SecretResolution.Failed
        return text.use { found -> SecretResolution.Resolved(Secret(found.reveal(CharArray::concatToString))) }
    }
}
