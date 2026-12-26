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
        description = "The network of Kortex: public, mesh, IPC and bootstrap listeners on TLS 1.3 of krypt, the " +
            "clients that call other services on the mesh or on the same host, the standard addons every service " +
            "carries, the contracts of the mesh and the enrollment of a service with its authority."
    }
}

val omittedProblem: String = "A problem of the server carries a code like an error, and the code is all a client reads"

kapi {
    openApi("openapi") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/openapi.yaml")) }
        packageName = "com.davils.kortex.network.api.system"
        apiName = "System"
        acknowledge("codegen.schema.unchecked", "The instance is a UUID this service creates and only writes")
        artifacts {
            models = true
            server = true
        }
    }
    openApi("control-plane") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/control-plane.yaml")) }
        packageName = "com.davils.kortex.network.api.controlplane"
        apiName = "ControlPlane"
        acknowledge("codegen.media-type.omitted", omittedProblem)
        artifacts {
            client = true
            server = true
        }
    }
    openApi("authority") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/authority.yaml")) }
        packageName = "com.davils.kortex.network.api.authority"
        apiName = "Authority"
        acknowledge("codegen.media-type.omitted", omittedProblem)
        artifacts {
            client = true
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
    api(libs.krypt.core)
    api(libs.krypt.primitive)
    api(libs.krypt.x509)
    api(libs.krypt.keystore)
    api(libs.krypt.spiffe)
    api(libs.krypt.tls)
    api(libs.konnect.ipc.core)
    api(libs.konnect.ipc.server)
    api(libs.kapi.runtime.server)
    api(libs.kapi.runtime.client)
    api(libs.ktor.client.core)
    api(libs.ktor.server.core)
    api(libs.ktor.server.netty)
    implementation(libs.kapi.runtime.server.tls)
    implementation(libs.kapi.runtime.server.ipc)
    implementation(libs.kollect.exposition)
    implementation(libs.konnect.ipc.client)
    implementation(libs.kontinuity.core)
    implementation(libs.kontinuity.retry)
    implementation(libs.kontinuity.policy)
    implementation(libs.kontinuity.adaptive)
    implementation(libs.ktor.client.java)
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
    dependencies.add(project.dependencies.create(libs.ktor.server.test.host.get()))
}

val precedingSuites: List<String> = listOf("core")

tasks.matching { task -> task.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> ":kortex-$suite:integrationTest" })
}
