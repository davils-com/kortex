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

import com.davils.kapi.codegen.gradle.Visibility

plugins {
    id("kortex.example")
    id("kortex.serialization")
    id("kortex.api")
}

application {
    mainClass = "com.davils.kortex.example.MainKt"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED", "-Dslf4j.internal.verbosity=ERROR")
}

kreate {
    project {
        description = "A mesh of Kortex to read and to start: three control planes on three members of etcd that " +
            "look after the life of the mesh, agents that assess and answer, and agents that book payments in " +
            "Postgres, each with its own identity and scaled on its own. Never published."
    }
}

kapi {
    openApi("ai") {
        packageName = "com.davils.kortex.example.ai.api"
        apiName = "Ai"
        visibility = Visibility.Internal
        artifacts {
            client = true
            server = true
        }
    }
    openApi("checkout") {
        packageName = "com.davils.kortex.example.payment.checkout.api"
        apiName = "Checkout"
        visibility = Visibility.Internal
        artifacts {
            client = false
            server = true
        }
    }
    openApi("payment") {
        packageName = "com.davils.kortex.example.payment.api"
        apiName = "Payment"
        visibility = Visibility.Internal
        artifacts {
            client = true
            server = true
        }
    }
}

dependencies {
    implementation(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-service"))
    implementation(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-guard"))
    implementation(project(":kortex-addon:kortex-addon-config"))
    implementation(project(":kortex-addon:kortex-addon-filesystem"))
    implementation(project(":kortex-addon:kortex-addon-job"))
    implementation(project(":kortex-addon:kortex-addon-postgres"))
    implementation(project(":kortex-addon:kortex-addon-redis"))
    implementation(project(":kortex-agent"))
    implementation(project(":kortex-control-plane"))
    implementation(project(":kortex-core"))
    implementation(project(":kortex-network"))
    implementation(libs.katalog.files)
    implementation(libs.krypt.authority)
    implementation(libs.ktor.client.java)
    implementation(libs.kvant.core)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
}

val precedingSuites: List<String> = listOf("core", "network", "agent")

tasks.matching { task -> task.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> ":kortex-$suite:integrationTest" })
}
