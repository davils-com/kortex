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
        description = "The store of Kortex in the manner of etcd: revisions, ranges, transactions, watches, leases " +
            "and compaction within a quota, kept in memory and guarded by grants per principal."
    }
}

kapi {
    openApi("store") {
        packageName = "com.davils.kortex.store.api"
        apiName = "Store"
        artifacts {
            models = true
            server = true
        }
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-server"))
    api(libs.kotlinx.io.bytestring)
    api(libs.kapi.runtime.server)
    api(project(":kortex-raft"))
    implementation(libs.kotlinx.serialization.cbor)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.core.get()))
    dependencies.add(project.dependencies.create(libs.konnect.ipc.client.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.java.get()))
}
