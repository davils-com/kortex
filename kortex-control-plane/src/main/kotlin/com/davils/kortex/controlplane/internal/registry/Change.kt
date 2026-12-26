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

package com.davils.kortex.controlplane.internal.registry

internal sealed interface Change<out T> {
    val revision: Long

    val bytes: Int get() = 0

    sealed interface Mutation<out T> : Change<T>

    class Put<T>(override val revision: Long, val resource: T, override val bytes: Int = 0) : Mutation<T>

    class Deleted(override val revision: Long, val name: String) : Mutation<Nothing>

    class Cancelled(override val revision: Long) : Change<Nothing>

    class Bookmark(override val revision: Long) : Change<Nothing>
}
