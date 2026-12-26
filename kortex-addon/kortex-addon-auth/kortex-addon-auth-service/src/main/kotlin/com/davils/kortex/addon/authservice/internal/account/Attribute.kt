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

package com.davils.kortex.addon.authservice.internal.account

import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

internal class Attribute(
    val name: String,
    val value: String?,
    val sealed: ByteString?,
    val digest: ByteString? = null,
) {
    override fun toString(): String = "Attribute($name)"

    companion object {
        fun purpose(tenant: Uuid, account: Uuid, name: String): String = "attribute $tenant $account $name"
    }
}
