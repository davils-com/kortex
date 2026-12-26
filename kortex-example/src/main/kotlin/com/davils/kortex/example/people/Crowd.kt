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

import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.exists
import com.davils.katalog.files.readText
import com.davils.katalog.files.write
import com.davils.kortex.example.operator.FleetPlan
import com.davils.kortex.example.operator.Notes
import kotlinx.serialization.json.Json

internal class Crowd(private val directory: DiskDirectory, private val notes: Notes) {
    suspend fun find(name: String): Person? {
        val file = directory.file("$name.json")
        val isKnown = file.exists()
        return file.takeIf { isKnown }?.let { found -> Json.decodeFromString<Person>(found.readText()) }
    }

    suspend fun keep(person: Person) {
        directory.file("${person.name}.json").write(Json.encodeToString(person)) {
            createParents()
            ownerOnly()
        }
    }

    suspend fun named(name: String): Person? {
        val isName = FleetPlan.names.matches(name)
        val found = name.takeIf { isName }?.let { known -> find(known) }
        if (found == null) notes.refuse("nobody joined as '$name'")
        return found
    }

    override fun toString(): String = "Crowd($directory)"
}
