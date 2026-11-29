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

package com.davils.kortex.store.internal.replication

import kotlinx.serialization.Serializable

@Serializable
internal class WireCommand(
    val kind: Int,
    val request: ByteArray,
    val compares: List<WireCompare> = emptyList(),
    val success: List<WireOperation> = emptyList(),
    val failure: List<WireOperation> = emptyList(),
    val revision: Long = 0L,
    val lease: Long = 0L,
    val ttl: Long = 0L,
    val owner: String? = null,
)
