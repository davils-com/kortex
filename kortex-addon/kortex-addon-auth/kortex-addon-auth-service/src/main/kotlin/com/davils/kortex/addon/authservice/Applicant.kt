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

package com.davils.kortex.addon.authservice

import kotlinx.serialization.json.JsonElement

/**
 * A user who registers, as a [RegistrationCheck] sees them.
 *
 * @property tenant the short name of the tenant.
 * @property username the user name, or `null` without one.
 * @property email the mail address in lower case, not verified yet, or `null` without one.
 * @property phone the phone number in the form `+49301234567`, or `null` without one.
 * @property fields the values of the fields of the tenant that were filled in, by their name.
 * @since 1.0.0
 */
public class Applicant internal constructor(
    public val tenant: String,
    public val username: String?,
    public val email: String?,
    public val phone: String?,
    public val fields: Map<String, JsonElement>,
) {
    /**
     * Shows the tenant and the names of the fields, never a value.
     *
     * @return the applicant as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Applicant($tenant, ${fields.keys})"
}
