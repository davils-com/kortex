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
        description = "Test support for services of Kortex: a service started for one test with a deterministic " +
            "instance and stopped afterwards, in the manner of testApplication of Ktor, and an auth service that " +
            "signs tokens of users nobody had to register."
    }
}

dependencies {
    api(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-guard"))
    api(project(":kortex-core"))
    api(libs.krypt.tls)
    implementation(project(":kortex-network"))
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.java.get()))
}
