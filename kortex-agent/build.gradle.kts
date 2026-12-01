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
        description = "The agent of Kortex, which runs in every service of a mesh like a kubelet: it holds the " +
            "certificate of the service and renews it before it expires, registers the instance with the control " +
            "plane, keeps it alive and reports its readiness, finds the endpoints of other services for the clients " +
            "and lets only the callers that the access policies name call the service."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-server"))
    api(project(":kortex-client"))
    api(project(":kortex-authority"))
    api(project(":kortex-control-plane"))
    api(libs.krypt.core)
    api(libs.krypt.primitive)
    api(libs.krypt.keystore)
    api(libs.krypt.spiffe)
    api(libs.krypt.tls)
    api(libs.kapi.runtime.client)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-etcd")))
    dependencies.add(project.dependencies.create(libs.ktor.server.test.host.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.core.get()))
}
