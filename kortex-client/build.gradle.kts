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
        description = "The clients of Kortex: calls to other services on the mesh with mutual TLS of krypt or on the " +
            "same host over IPC, spread across their instances, with the resilience of kapi."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(libs.krypt.tls)
    api(libs.konnect.ipc.core)
    api(libs.kapi.runtime.client)
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.java)
    implementation(libs.konnect.ipc.client)
    implementation(libs.kontinuity.core)
    implementation(libs.kontinuity.retry)
    implementation(libs.kontinuity.policy)
    implementation(libs.kontinuity.adaptive)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-server")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
}
