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
        description = "The plugin of kron for services of Kortex: a scheduler in the scope, on the dispatcher and with " +
            "the clock, the randomness and the telemetry of the service, drained by its shutdown and, in a mesh, " +
            "coordinated through the control plane so that a job runs on one instance and every fire at most once."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-configuration"))
    api(libs.kron.core)
    api(libs.kotlinx.datetime)
    implementation(libs.kron.knot)
    implementation(libs.kotlinx.serialization.json)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-control-plane")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.kron.testing.get()))
    dependencies.add(project.dependencies.create(libs.konfetti.testing.get()))
}
