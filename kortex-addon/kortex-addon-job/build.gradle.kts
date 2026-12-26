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

plugins {
    id("kortex.jvm-library")
    id("kortex.serialization")
}

kreate {
    project {
        description = "The addon Jobs of Kortex on kron: scheduled jobs on every instance or on exactly one " +
            "of them, coordinated through the mesh, Postgres or files, with a board to operate " +
            "them."
    }
}

dependencies {
    api(project(":kortex-addon:kortex-addon-filesystem"))
    api(project(":kortex-core"))
    api(libs.kontinuity.retry)
    api(libs.kron.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kron.kaml)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-addon:kortex-addon-postgres")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.kheck.testing.get()))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.kron.testing.get()))
}

val precedingSuites: List<String> = listOf(
    ":kortex-core",
    ":kortex-network",
    ":kortex-agent",
    ":kortex-example",
    ":kortex-control-plane",
    ":kortex-addon:kortex-addon-filesystem",
    ":kortex-addon:kortex-addon-config",
    ":kortex-addon:kortex-addon-postgres",
    ":kortex-addon:kortex-addon-redis",
)

tasks.withType<Test>().matching { suite -> suite.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> "$suite:integrationTest" })
}
