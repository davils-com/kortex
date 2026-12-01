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
        description = "The entry point of services of Kortex: the command line, the configuration from files, " +
            "profiles, the environment and overrides read through Knot, secrets and key material from confined " +
            "directories, the guardrails of production and the service assembled and run until its shutdown."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-configuration"))
    api(libs.knot.configuration.store)
    implementation(libs.knot.configuration.catalog)
    implementation(libs.knot.filesystem.core)
    implementation(libs.knot.filesystem.local)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.knot.testing.get()))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
}
