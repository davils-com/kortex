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

package com.davils.kortex.addon.authguard

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authguard.permission.PermissionCatalog

/**
 * The checked description of [AuthGuard].
 *
 * Immutable and thread-safe.
 *
 * @property model what the section `auth-guard` can say.
 * @property impact what an auth service that does not answer for too long does to the agent.
 * @property catalog what the operations of the agent ask a caller for.
 * @since 1.0.0
 */
public class AuthGuardConfiguration internal constructor(
    public val model: AuthGuardModel,
    public val impact: Impact,
    public val catalog: PermissionCatalog,
) : Validatable {
    /**
     * Requires a valid [model].
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        with(model) { validate() }
    }

    /**
     * Shows the description.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthGuardConfiguration($model, impact=$impact, catalog=$catalog)"
}
