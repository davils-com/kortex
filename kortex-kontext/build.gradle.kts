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
}

kreate {
    project {
        description = "The dependency injection of services of Kortex: a container of kontext on the dispatcher and " +
            "with the telemetry of the service, the instances of its plugins as bindings, profiles that switch " +
            "between live and mock variants, its health in the readiness and its close in the shutdown."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(libs.kontext.core)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kontext.testing.get()))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
}
