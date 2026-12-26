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

package com.davils.kortex.addon.job.internal

import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme

internal class Places(mount: String, directory: String, lease: String) {
    private val root: Path = Path.parse("$mount://$directory/$lease")

    val records: Path = root.child("records")

    val claims: Path = root.child("claims")

    val guard: Path = root.child("lock")

    val fence: Path = root.child("fence")

    val temporary: Path = root.child("next.tmp")

    val scheme: Scheme = Scheme.of(mount)

    fun record(key: String): Path = records.child("$key.yaml")

    fun claim(key: String): Path = claims.child(key)
}
