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

package com.davils.kortex.core.coordination.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Fence

internal class Script(private val answers: List<Acquisition>) {
    private var next: Int = 0
    val released: MutableList<Fence> = mutableListOf()

    fun acquire(): Acquisition {
        val answer = answers[minOf(a = next, b = answers.lastIndex)]
        next += 1
        return answer
    }
}
