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

package com.davils.kortex.addon.authguard.permission

/**
 * What a call is about, such as one account.
 *
 * Immutable and thread-safe.
 *
 * @property type the type, as the permission declares it.
 * @property id the id of the resource in the agent.
 * @property unit the id of the unit of the tenant it belongs to, such as a branch; a role that is limited to a unit
 * covers only resources that name theirs.
 * @property owner the subject of the user it belongs to, for rules about the own resources.
 * @since 1.0.0
 */
public class Resource(
    public val type: String,
    public val id: String,
    public val unit: String? = null,
    public val owner: String? = null,
) {
    /**
     * Shows the type; the id may name a person.
     *
     * @return the resource as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Resource($type)"
}
