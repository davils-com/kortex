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

package com.davils.kortex.addon.authguard.internal.running

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.internal.change.Watch
import com.davils.kortex.addon.authguard.internal.permission.Judge
import com.davils.kortex.addon.authguard.internal.permission.Verdicts
import com.davils.kortex.addon.authguard.internal.token.AgentTokens
import com.davils.kortex.addon.authguard.internal.token.Decisions
import com.davils.kortex.addon.authguard.internal.token.TokenChecks
import com.davils.kortex.addon.authguard.shared.ClientAddresses
import kotlin.time.Clock

internal class OpenGuard(
    val watch: Watch,
    val checks: TokenChecks,
    val tokens: AgentTokens,
    val decisions: Decisions,
    val clock: Clock,
    val judge: Judge,
    val verdicts: Verdicts,
    val addresses: ClientAddresses,
)
