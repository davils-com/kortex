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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.PUBLIC
import com.davils.kortex.addon.postgres.internal.identifiers
import com.davils.kortex.addon.postgres.internal.schemaPrefix
import com.davils.kortex.addon.postgres.internal.setting
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kostgres.core.tenancy.TenancyBuilder
import com.davils.kostgres.core.tenancy.TenancyMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * How a [PostgresModel] keeps the tenants of a service apart.
 *
 * Immutable and thread-safe.
 *
 * @property mode whether the rows or the schemas of the tenants are kept apart.
 * @property setting the setting that holds the tenant for the policies of the rows.
 * @property schemaPrefix what the name of the schema of a tenant starts with.
 * @param sharedSchemaNames the schemas every tenant sees.
 * @since 1.0.0
 */
@Serializable
public class PostgresTenancyModel(
    public val mode: TenancyMode = TenancyMode.Disabled,
    public val setting: String = TenancyBuilder.DEFAULT_SETTING,
    public val schemaPrefix: String = TenancyBuilder.DEFAULT_SCHEMA_PREFIX,
    @SerialName("sharedSchemas")
    private val sharedSchemaNames: List<String> = listOf(PUBLIC),
) : Validatable {
    /**
     * The schemas every tenant sees.
     *
     * @since 1.0.0
     */
    @Transient
    public val sharedSchemas: List<String> = sharedSchemaNames.immutableList()

    private val facts: List<Any?> get() = listOf(mode, setting, schemaPrefix, sharedSchemaNames)

    /**
     * Requires every value of the tenancy to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        setting(::setting, setting)
        schemaPrefix(::schemaPrefix, schemaPrefix)
        identifiers(::sharedSchemas, sharedSchemas)
    }

    /**
     * Compares the tenancy.
     *
     * @param other the other object.
     * @return `true` if [other] is the same tenancy.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresTenancyModel && facts == other.facts

    /**
     * Hashes the tenancy.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the tenancy, never a secret.
     *
     * @return the tenancy as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresTenancyModel(mode=$mode, setting=${shown(setting)}, schemaPrefix=${shown(schemaPrefix)}, " +
            "sharedSchemas=${shown(sharedSchemas)})"
}
