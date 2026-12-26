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

package com.davils.kortex.addon.authguard.shared

import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.internal.permission.Conditions
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId

/**
 * Tells whether the agents can read a condition, before a policy that has it is stored.
 *
 * Stateless.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object ConditionForms {
    private val ages: LongRange = 1..Long.MAX_VALUE
    private val forms: Map<String, suspend (AgentsCondition) -> Boolean> = mapOf(
        Conditions.TEXT to { condition -> isNamed(condition) && isUnlimited(condition) && isListed(condition) },
        Conditions.NUMBER to { condition -> isNumber(condition) },
        Conditions.FLAG to { condition -> isNamed(condition) && isUnlimited(condition) && isFlag(condition) },
        Conditions.OWNER to { condition ->
            condition.name == null && condition.values == null && isUnlimited(condition)
        },
        Conditions.TIME to { condition -> isTime(condition) },
        Conditions.NETWORK to { condition ->
            val areNetworks = condition.values.orEmpty().all { text -> IpNetwork.parseOrNull(text) != null }
            condition.name == null && isUnlimited(condition) && isListed(condition) && areNetworks
        },
        Conditions.ASSURANCE to { condition -> isAssurance(condition) },
    )

    /**
     * Tells whether every agent of this version understands a condition.
     *
     * @param condition the condition.
     * @return `false` for a kind nobody knows, and for a value that cannot be read.
     * @since 1.0.0
     */
    public suspend fun isReadable(condition: AgentsCondition): Boolean =
        forms[condition.kind]?.invoke(condition) ?: false

    private fun isNamed(condition: AgentsCondition): Boolean = !condition.name.isNullOrBlank()

    private fun isUnlimited(condition: AgentsCondition): Boolean = condition.least == null && condition.most == null

    private fun isListed(condition: AgentsCondition): Boolean = !condition.values.isNullOrEmpty()

    private fun isFlag(condition: AgentsCondition): Boolean {
        val values = condition.values.orEmpty()
        return values.isNotEmpty() && values.all { value -> value.toBooleanStrictOrNull() != null }
    }

    private fun isNumber(condition: AgentsCondition): Boolean {
        val told = condition.values.orEmpty() + listOfNotNull(condition.least, condition.most)
        val areNumbers = told.all { text -> text.toBigDecimalOrNull() != null }
        return isNamed(condition) && told.isNotEmpty() && areNumbers
    }

    private suspend fun isTime(condition: AgentsCondition): Boolean = attempted {
        val _ = ZoneId.of(checkNotNull(condition.name))
        val days = condition.values?.map { day -> DayOfWeek.valueOf(day.uppercase()) }
        val times = listOfNotNull(condition.least, condition.most).map(LocalTime::parse)
        !days.isNullOrEmpty() || times.isNotEmpty()
    }.getOrNull() ?: false

    private fun isAssurance(condition: AgentsCondition): Boolean {
        val isLevel = condition.least?.let { name -> Assurance.entries.any { level -> level.name == name } }
        val isAge = condition.most?.let { text -> text.toLongOrNull() in ages }
        val isPlain = condition.name == null && condition.values == null
        val told = listOfNotNull(isLevel, isAge)
        return isPlain && told.isNotEmpty() && told.all { isKnown -> isKnown }
    }
}
