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

package com.davils.kortex.agent.internal

import com.davils.kortex.core.flags.FlagBucket
import com.davils.kortex.core.flags.FlagDefinition
import com.davils.kortex.core.flags.FlagRule
import com.davils.kortex.core.flags.FlagSource
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagRuleBucket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class FlagFeed(private val service: String) : FlagSource {
    private val flags: MutableStateFlow<Map<String, ControlPlaneFlag>> = MutableStateFlow(emptyMap())

    fun update(known: Map<String, ControlPlaneFlag>) {
        flags.value = known
    }

    override fun definitions(): Flow<Collection<FlagDefinition>> {
        val mine = flags.map { known -> definitionsOf(known.values) }
        return mine.distinctUntilChanged()
    }

    private fun definitionsOf(known: Collection<ControlPlaneFlag>): List<FlagDefinition> {
        val mine = known.filter { flag -> flag.service == service }
        val chosen = mine.groupBy { flag -> flag.flag }.values.map { same -> same.minBy { flag -> flag.metadata.name } }
        return chosen.map(::definitionOf)
    }
}

internal fun definitionOf(flag: ControlPlaneFlag): FlagDefinition = FlagDefinition(
    name = flag.flag,
    salt = flag.salt ?: flag.metadata.name,
    rules = flag.rules.map(::ruleOf),
    fallback = flag.fallback,
)

private fun ruleOf(rule: ControlPlaneFlagRule): FlagRule = FlagRule(
    value = rule.value,
    versions = rule.versions.orEmpty().toSet(),
    cells = rule.cells.orEmpty().toSet(),
    regions = rule.regions.orEmpty().toSet(),
    zones = rule.zones.orEmpty().toSet(),
    basisPoints = rule.basisPoints ?: FlagRule.FULL,
    bucket = FlagBucket.Subject.takeIf { rule.bucket == ControlPlaneFlagRuleBucket.SUBJECT } ?: FlagBucket.Instance,
)
