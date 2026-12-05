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
        description = "The authority of Kortex: issues the X.509-SVIDs of the mesh with a certificate authority of " +
            "krypt whose key stays with the application, enrolls services with single-use join tokens and renews " +
            "their certificates over mutual TLS, keeping its state in etcd."
    }
}

kapi {
    openApi("authority") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/authority.yaml")) }
        packageName = "com.davils.kortex.authority.api"
        apiName = "Authority"
        artifacts {
            client = true
            server = true
        }
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-server"))
    api(project(":kortex-client"))
    api(project(":kortex-etcd"))
    api(libs.krypt.core)
    api(libs.krypt.primitive)
    api(libs.krypt.x509)
    api(libs.krypt.authority)
    api(libs.krypt.keystore)
    api(libs.krypt.spiffe)
    api(libs.krypt.tls)
    api(libs.kapi.runtime.server)
    api(libs.kapi.runtime.client)
    implementation(libs.ktor.client.java)
    implementation(libs.kotlinx.serialization.cbor)
    implementation(libs.kvant.concurrency)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
}
