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

/**
 * The identity of a lease, a positive number the store draws from the secure randomness of the service.
 *
 * @property value the number.
 * @throws IllegalArgumentException when [value] is not positive.
 * @since 1.0.0
 */
@JvmInline
public value class LeaseId(public val value: Long) {
    init {
        require(value > 0L) { "A lease is identified by a positive number, but was $value" }
    }

    override fun toString(): String = "LeaseId($value)"
}
