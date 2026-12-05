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
        description = "The control plane of Kortex in the manner of Kubernetes: the instances, endpoints, roles, role " +
            "bindings and access policies of a mesh in etcd, with list, watch, role-based access and an endpoint " +
            "controller under a mutex of etcd."
    }
}

kapi {
    openApi("control-plane") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/control-plane.yaml")) }
        packageName = "com.davils.kortex.controlplane.api"
        apiName = "ControlPlane"
        artifacts {
            client = true
            server = true
        }
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-server"))
    api(project(":kortex-etcd"))
    api(project(":kortex-client"))
    implementation(project(":kortex-authority"))
    api(libs.krypt.spiffe)
    api(libs.kapi.runtime.server)
    api(libs.kapi.runtime.client)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kvant.concurrency)
    implementation(libs.kvant.sync)
    implementation(libs.kotlinx.collections.immutable)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-client")))
}
