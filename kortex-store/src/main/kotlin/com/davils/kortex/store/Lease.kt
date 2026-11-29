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

package com.davils.kortex.store

import kotlin.time.Duration

/**
 * A lease of the store: the keys bound to it are deleted when it is revoked or its time to live passes without a
 * keep-alive.
 *
 * @property id the identity.
 * @property ttl the time to live it was granted.
 * @property remaining the time left before it ends unless it is kept alive.
 * @property keys how many keys are bound to it.
 * @since 1.0.0
 */
public class Lease(
    public val id: LeaseId,
    public val ttl: Duration,
    public val remaining: Duration,
    public val keys: Int,
) {
    private val fields: List<Any?> get() = listOf(id, ttl, remaining, keys)

    override fun equals(other: Any?): Boolean = other is Lease && other.fields == fields

    override fun hashCode(): Int = fields.hashCode()

    override fun toString(): String = "Lease(${id.value}, ttl=$ttl, remaining=$remaining, keys=$keys)"
}
