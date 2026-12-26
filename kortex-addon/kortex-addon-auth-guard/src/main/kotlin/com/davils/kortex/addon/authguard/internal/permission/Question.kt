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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.permission.Attribute
import com.davils.kortex.addon.authguard.permission.Resource
import kotlin.time.Instant

internal class Question(
    val permission: String,
    val subject: String,
    val at: Instant,
    val isTyped: Boolean,
    val isEarly: Boolean = false,
    val resource: Resource? = null,
    val attributes: Map<String, Attribute> = emptyMap(),
    val address: IpAddress? = null,
    val assurance: Assurance? = null,
    val authenticatedAt: Instant? = null,
)
