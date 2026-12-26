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
        description = "The addon AuthGuard of Kortex: every agent checks the tokens of the users and services an " +
            "auth service signed and decides with the permissions of their tenant, without a call for each request " +
            "and without a database."
    }
}

val omittedProblem: String = "A problem of the server carries a code like an error, and the code is all a client reads"

kapi {
    openApi("agents") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/agents.yaml")) }
        packageName = "com.davils.kortex.addon.authguard.api"
        apiName = "Agents"
        acknowledge("codegen.media-type.omitted", omittedProblem)
        artifacts {
            client = true
            server = true
        }
    }
}

dependencies {
    api(project(":kortex-core"))
    api(project(":kortex-network"))
    api(libs.krypt.jose)
    api(libs.konnect.internet.protocol)
    implementation(libs.kontinuity.cache)
    implementation(libs.kotlinx.serialization.json)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.java.get()))
}

val precedingSuites: List<String> = listOf(
    ":kortex-core",
    ":kortex-network",
    ":kortex-agent",
    ":kortex-example",
    ":kortex-control-plane",
    ":kortex-addon:kortex-addon-filesystem",
    ":kortex-addon:kortex-addon-config",
    ":kortex-addon:kortex-addon-postgres",
    ":kortex-addon:kortex-addon-redis",
    ":kortex-addon:kortex-addon-job",
)

tasks.withType<Test>().matching { suite -> suite.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> "$suite:integrationTest" })
}
