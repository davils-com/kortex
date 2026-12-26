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

package com.davils.kortex.example.people

import com.davils.katalog.files.Disk
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.launch.launch
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.operator.Notes
import com.davils.kortex.example.operator.OperatorSection
import com.davils.kortex.example.operator.errand
import com.davils.kortex.example.operator.planOf
import com.davils.kortex.example.release

internal val visits: Map<String, suspend (Visit, List<String>) -> Unit> = mapOf(
    "join" to { visit, words -> visit.people.join(words.first()) },
    "own" to { visit, words -> visit.people.own(words.first()) },
    "trust" to { visit, words -> visit.people.trust(owner = words.first(), name = words.last()) },
    "distrust" to { visit, words -> visit.people.distrust(owner = words.first(), name = words.last()) },
    "pay" to { visit, words ->
        val [name, key, cents] = words
        val amount = cents.toLongOrNull()
        if (amount == null) visit.notes.refuse("pay needs an amount in cents")
        if (amount != null) visit.shop.pay(name = name, key = key, amount = amount)
    },
)

private val sizes: Map<String, Int> = mapOf("join" to 1, "own" to 1, "trust" to 2, "distrust" to 2, "pay" to 3)

internal suspend fun visit(command: String, words: List<String>, options: List<String>): RoleExit {
    val notes = Notes()
    val size = sizes.getValue(command)
    if (words.size != size) {
        notes.refuse("$command needs $size words")
        return notes.exit(RoleExit(code = 0))
    }
    val exit = launch(options) {
        name = OPERATOR
        version = release
        sections(OperatorSection, PeopleSection)
        kortex { settings ->
            val places = Places()
            settings[PeopleSection].applyTo(places)
            val plan = planOf(settings)
            val materials = settings.materials
            kaddon {
                install(
                    errand(notes, needs = { serviceExtensions() }) {
                        val crowd = Crowd(Disk(dispatcher).directory("${plan.data}/people"), notes)
                        val people = People(
                            places = places,
                            crowd = crowd,
                            materials = materials,
                            clock = clock,
                            notes = notes,
                        )
                        val shop = Shop(places = places, crowd = crowd, notes = notes)
                        visits.getValue(command)(Visit(people = people, shop = shop, notes = notes), words)
                    },
                )
            }
        }
    }
    return notes.exit(exit)
}
