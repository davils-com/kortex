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

package com.davils.kortex.addon.job.fixture

import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal class Tuned : TuningSource {
    private val patches: MutableStateFlow<RemotePatch?> = MutableStateFlow(null)
    private var revision: Long = 0L
    val answers: MutableList<Boolean> = mutableListOf()

    fun say(text: String) {
        val patch = Json.parseToJsonElement(text).jsonObject
        revision += 1L
        patches.value = RemotePatch(patch = patch, source = "tests", revision = revision)
    }

    override fun patchesOf(section: String): Flow<RemotePatch?> = patches

    override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
        answers += isApplied
    }
}
