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
        description = "The addon Config of Kortex: the configuration files of a service read again while it " +
            "runs and handed to its tunable sections, and typed configurations of its own on a " +
            "mount of the addon FileSystem."
    }
}

dependencies {
    api(project(":kortex-addon:kortex-addon-filesystem"))
    api(project(":kortex-core"))
    api(libs.konfig.store)
    implementation(libs.konfig.catalog)
    implementation(libs.kotlinx.serialization.json)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.katalog.testing.get()))
    dependencies.add(project.dependencies.create(libs.katalog.files.get()))
}

val precedingSuites: List<String> = listOf(
    ":kortex-core",
    ":kortex-network",
    ":kortex-agent",
    ":kortex-example",
    ":kortex-control-plane",
    ":kortex-addon:kortex-addon-filesystem",
)

tasks.withType<Test>().matching { suite -> suite.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> "$suite:integrationTest" })
}
