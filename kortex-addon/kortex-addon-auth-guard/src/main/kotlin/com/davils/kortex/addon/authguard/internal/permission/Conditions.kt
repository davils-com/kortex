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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.permission.Attribute
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaInstant

internal object Conditions {
    const val TEXT: String = "text"
    const val NUMBER: String = "number"
    const val FLAG: String = "flag"
    const val OWNER: String = "owner"
    const val TIME: String = "time"
    const val NETWORK: String = "network"
    const val ASSURANCE: String = "assurance"

    private const val MIDNIGHT: String = "00:00"

    private val checks: Map<String, suspend (AgentsCondition, Question) -> Truth> = mapOf(
        TEXT to { condition, question -> text(condition, question) },
        NUMBER to { condition, question -> number(condition, question) },
        FLAG to { condition, question -> flag(condition, question) },
        OWNER to { condition, question -> owner(condition, question) },
        TIME to { condition, question -> time(condition, question) },
        NETWORK to { condition, question -> network(condition, question) },
        ASSURANCE to { condition, question -> assurance(condition, question) },
    )

    suspend fun check(condition: AgentsCondition, question: Question): Truth {
        val check = checks[condition.kind] ?: return Truth.Unknown
        return check(condition, question)
    }

    private fun text(condition: AgentsCondition, question: Question): Truth {
        val told = question.attributes[condition.name] as? Attribute.Text ?: return Truth.Unknown
        return Truth.of(told.value in condition.values.orEmpty())
    }

    private fun number(condition: AgentsCondition, question: Question): Truth {
        val told = question.attributes[condition.name] as? Attribute.Number ?: return Truth.Unknown
        val values = condition.values?.map(::numberOf)
        val limits = listOf(condition.least, condition.most).map { limit -> limit?.let(::numberOf) }
        val [least, most] = limits
        val isReadable = values.orEmpty().none { value -> value == null } &&
            isRead(condition.least, least) &&
            isRead(condition.most, most)
        val isNamed = values == null || values.any { value -> value?.compareTo(told.value) == 0 }
        val isWithin = (least == null || told.value >= least) && (most == null || told.value <= most)
        return Truth.of(isNamed && isWithin).takeIf { isReadable } ?: Truth.Unknown
    }

    private fun flag(condition: AgentsCondition, question: Question): Truth {
        val told = question.attributes[condition.name] as? Attribute.Flag ?: return Truth.Unknown
        return Truth.of("${told.isSet}" in condition.values.orEmpty())
    }

    private fun owner(condition: AgentsCondition, question: Question): Truth {
        val owner = question.resource?.owner
        if (owner == null || condition.values != null) return Truth.Unknown
        return Truth.of(owner == question.subject)
    }

    private suspend fun time(condition: AgentsCondition, question: Question): Truth = attempted {
        val zone = ZoneId.of(checkNotNull(condition.name))
        val now = ZonedDateTime.ofInstant(question.at.toJavaInstant(), zone)
        val days = condition.values?.map { day -> DayOfWeek.valueOf(day.uppercase()) }
        val begin = LocalTime.parse(condition.least ?: MIDNIGHT)
        val end = condition.most?.let(LocalTime::parse) ?: LocalTime.MAX
        val time = now.toLocalTime()
        val isOvernight = begin > end
        val isMorning = isOvernight && time < end
        val isBefore = isOvernight || time < end
        val isBegun = time >= begin
        val isWithin = listOf(isBegun, isBefore).all { found -> found }
        val day = now.minusDays(1L.takeIf { isMorning } ?: 0L).dayOfWeek
        val isDay = days == null || day in days
        Truth.of(isDay && (isMorning || isWithin))
    }.getOrNull() ?: Truth.Unknown

    private fun network(condition: AgentsCondition, question: Question): Truth {
        val listed = condition.values.orEmpty()
        val networks = listed.mapNotNull(IpNetwork::parseOrNull)
        val address = question.address
        if (address == null || networks.size < listed.size) return Truth.Unknown
        return Truth.of(networks.any { network -> address in network })
    }

    private fun assurance(condition: AgentsCondition, question: Question): Truth {
        val least = condition.least?.let { name -> Assurance.entries.find { level -> level.name == name } }
        val most = condition.most?.toLongOrNull()
        val isReadable = isRead(condition.least, least) && isRead(condition.most, most)
        val strength = question.assurance?.let { level -> Truth.of(least == null || level.satisfies(least)) }
        val since = question.authenticatedAt
        val freshness = since?.let { at -> Truth.of(most == null || question.at - at <= most.seconds) }
        val isStrengthAsked = least != null
        val isFreshnessAsked = most != null
        val parts = listOfNotNull(
            (strength ?: Truth.Unknown).takeIf { isStrengthAsked },
            (freshness ?: Truth.Unknown).takeIf { isFreshnessAsked },
        )
        return Truth.all(parts).takeIf { isReadable } ?: Truth.Unknown
    }

    private fun isRead(text: String?, value: Any?): Boolean = text == null || value != null

    private fun numberOf(text: String): BigDecimal? = text.toBigDecimalOrNull()
}
