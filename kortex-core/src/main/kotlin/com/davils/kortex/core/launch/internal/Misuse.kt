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

package com.davils.kortex.core.launch.internal

import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.store.StoreLimits

private const val CONFIG: String = "--config"
private const val CONFIG_SHORT: String = "-c"

private val CONFIG_OPTIONS: Set<String> = setOf(CONFIG, CONFIG_SHORT)
private val JOINED: List<String> = CONFIG_OPTIONS.map { option -> "$option=" }

internal fun misuseOf(parameters: LaunchParameters, arguments: List<String>): String? {
    val profiles = parameters.profiles
    val files = parameters.configs.size * (1 + profiles.size)
    val isRepeated = profiles.distinct().size < profiles.size
    val isManyFold = files > StoreLimits.MAX_SCOPES
    val isOverridden = parameters.overrides.size > ConfigurationLimits.MAX_OVERRIDES
    return emptinessOf(parameters, arguments)
        ?: "--profile names a profile twice".takeIf { isRepeated }
        ?: "--config and --profile name $files files, at most ${StoreLimits.MAX_SCOPES} are read".takeIf { isManyFold }
        ?: "--set is given more than ${ConfigurationLimits.MAX_OVERRIDES} times".takeIf { isOverridden }
}

private fun emptinessOf(parameters: LaunchParameters, arguments: List<String>): String? {
    val isJoined = arguments.any { argument -> argument in JOINED }
    val isSplit = arguments.zipWithNext().any { (option, value) -> option in CONFIG_OPTIONS && value.isBlank() }
    val isConfigEmpty = isJoined || isSplit || parameters.configs.any(String::isBlank)
    val directories = mapOf("--secrets" to parameters.secrets, "--schema" to parameters.schema)
    val given = directories.filterValues { directory -> directory != null && directory.isBlank() }
    val empty = listOf(CONFIG).filter { isConfigEmpty } + given.keys
    return "an option names no directory: ${empty.joinToString()}".takeIf { empty.isNotEmpty() }
}
