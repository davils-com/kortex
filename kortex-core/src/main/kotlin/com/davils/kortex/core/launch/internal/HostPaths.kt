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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.launch.internal

import com.davils.katalog.directories.HostPath
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.text.SafeText
import kotlin.io.path.Path
import kotlin.io.path.absolute

private const val UPWARDS: String = ".."

internal fun hostPathOf(option: String, directory: String): HostPath {
    val resolved = isolated {
        val absolute = Path(directory).absolute()
        val isClimbing = absolute.any { name -> name.toString() == UPWARDS }
        val climbed = absolute.takeIf { isClimbing }?.let { path -> isolated { path.toRealPath() }.getOrNull() }
        HostPath.parse((climbed ?: absolute.normalize()).toString())
    }
    return resolved.getOrElse { cause ->
        val shown = SafeText.quoted(directory)
        throw UnmountableDirectory("$option $shown is no path of a directory of this system", cause)
    }
}
