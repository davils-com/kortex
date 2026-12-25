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

package com.davils.kortex.agent.internal

import kotlin.time.Duration

internal sealed interface Seen<out T> {
    class Put<out T>(val name: String, val resource: T, val revision: Long = 0L) : Seen<T>

    class Deleted(val name: String, val revision: Long = 0L) : Seen<Nothing>

    class Bookmark(val revision: Long) : Seen<Nothing>

    class Ended(val retryAfter: Duration) : Seen<Nothing>

    object Lost : Seen<Nothing>
}
