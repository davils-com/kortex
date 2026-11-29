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
        description = "Raft for Kortex: a deterministic core with pre-vote, check-quorum, pipelined replication, " +
            "ReadIndex, learners, single-server membership changes, snapshots and leadership transfer, and a driver " +
            "that runs it on coroutines over storage and transport the application hands in."
    }
}

kapi {
    openApi("raft") {
        packageName = "com.davils.kortex.raft.api"
        apiName = "Raft"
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
    api(libs.kotlinx.io.bytestring)
    api(libs.kotlinx.coroutines.core)
    api(libs.kapi.runtime.server)
    api(libs.kapi.runtime.client)
    implementation(libs.kotlinx.serialization.cbor)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
}
