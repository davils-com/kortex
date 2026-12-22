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
    id("kortex.api")
}

kreate {
    project {
        description = "The listeners of Kortex: public, mesh, IPC and bootstrap listeners on Ktor, TLS 1.3 through " +
            "krypt terminated in Netty, and the standard plugins every service carries."
    }
}

kapi {
    openApi("openapi") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/openapi.yaml")) }
        packageName = "com.davils.kortex.server.system"
        apiName = "System"
        artifacts {
            models = true
            server = true
        }
    }
}

dependencies {
    constraints {
        implementation(libs.ktor.sse)
        implementation(libs.ktor.websocket.serialization)
    }
    api(project(":kortex-core"))
    api(libs.krypt.tls)
    implementation(libs.krypt.spiffe)
    api(libs.konnect.ipc.core)
    api(libs.konnect.ipc.server)
    api(libs.kapi.runtime.server)
    implementation(libs.kapi.runtime.server.tls)
    implementation(libs.kapi.runtime.server.ipc)
    implementation(libs.kollect.exposition)
    implementation(libs.kontinuity.adaptive)
    api(libs.ktor.server.core)
    api(libs.ktor.server.netty)
    runtimeOnly(libs.netty.transport.classes.epoll)
    runtimeOnly(libs.netty.transport.classes.kqueue)
}

val nativeTransports: List<String> = listOf(
    "netty-transport-native-epoll",
    "netty-transport-native-kqueue",
    "netty-codec-native-quic",
)

configurations.configureEach {
    nativeTransports.forEach { module -> exclude(mapOf("group" to "io.netty", "module" to module)) }
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.core.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.java.get()))
    dependencies.add(project.dependencies.create(libs.ktor.server.test.host.get()))
    dependencies.add(project.dependencies.create(libs.konnect.ipc.client.get()))
}
