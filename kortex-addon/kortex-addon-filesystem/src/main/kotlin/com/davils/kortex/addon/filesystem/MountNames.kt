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

package com.davils.kortex.addon.filesystem

import com.davils.katalog.core.path.Scheme

internal const val MOUNT_MESSAGE: String =
    "must be named by lower-case letters, digits, + - and ., starting with a letter, and not file"

internal fun isMountName(name: String): Boolean = Scheme.isValid(name) && name != Scheme.FILE.value
