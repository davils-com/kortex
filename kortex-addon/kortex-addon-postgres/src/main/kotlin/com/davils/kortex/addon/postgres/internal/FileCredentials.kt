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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.configuration.Materials
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.credentials.CredentialsProvider

internal class FileCredentials(
    private val user: String,
    private val file: String,
    private val materials: Materials,
) : CredentialsProvider {
    override suspend fun credentials(): Credentials {
        val password = checkNotNull(materials.secret(file).getOrNull()) { "The password file cannot be read" }
        return Credentials.Password(user = user, password = password)
    }

    override fun toString(): String = "FileCredentials(${shown(user)})"
}
