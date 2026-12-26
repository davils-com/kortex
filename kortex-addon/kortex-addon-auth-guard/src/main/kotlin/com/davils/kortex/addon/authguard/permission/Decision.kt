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

package com.davils.kortex.addon.authguard.permission

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * Whether a call may go on, and why.
 *
 * Immutable and thread-safe.
 *
 * @property permission what was asked for.
 * @property reason why the call may go on or not.
 * @property version the version of the policy of the tenant that decided; `0` if none did.
 * @property isProbed whether the call goes on only because the tenant tries its policy out.
 * @param takenSteps what each rule about the permission said.
 * @since 1.0.0
 */
public class Decision internal constructor(
    public val permission: String,
    public val reason: DecisionReason,
    public val version: Long = 0,
    public val isProbed: Boolean = false,
    takenSteps: List<DecisionStep> = emptyList(),
) {
    /**
     * Whether the call may go on.
     *
     * @since 1.0.0
     */
    public val isAllowed: Boolean get() = isProbed || reason == DecisionReason.Granted

    /**
     * What each rule about the permission said, for whoever has to find out why somebody may not do something.
     *
     * @since 1.0.0
     */
    public val steps: List<DecisionStep> = takenSteps.immutableList()

    /**
     * Shows the decision without the caller or the resource.
     *
     * @return the decision as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "Decision($permission, $reason, isAllowed=$isAllowed, version=$version, steps=$steps)"
}
