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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.platform.HostPlatform
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val ARCHITECTURE: String = "amd64"

class LocalGroundTest : FunSpec({
    context("the local ground") {
        test("knows who may read a file on every system but Windows") {
            val expected = mapOf("Linux" to true, "Mac OS X" to true, "Windows Server 2025" to false)
            expected.forEach { (name, isTold) ->
                LocalGround.tellsReaders(HostPlatform.of(osName = name, osArch = ARCHITECTURE)) shouldBe isTold
            }
            LocalGround.tellsReaders(null) shouldBe true
        }
    }
})
