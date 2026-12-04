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

package com.davils.kortex.core.flags.fixture

import com.davils.kortex.core.flags.FlagContext
import com.davils.kortex.core.flags.FlagDefinition
import com.davils.kortex.core.flags.FlagRule

internal const val INSTANCE: String = "019ad1e0-0000-7000-8000-000000000001"
internal const val VERSION: String = "1.4.0"
internal const val ZONE: String = "zone-a"
internal const val CHECKOUT: String = "new-checkout"

internal val here: FlagContext = FlagContext(instance = INSTANCE, version = VERSION, zone = ZONE)

internal fun definitionOf(vararg rules: FlagRule, fallback: String? = null): FlagDefinition =
    FlagDefinition(name = CHECKOUT, salt = CHECKOUT, rules = rules.toList(), fallback = fallback)
