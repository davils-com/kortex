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
        description = "The addon Auth of Kortex: the accounts of the users of every tenant in Postgres, their " +
            "registration, login with a second factor and sessions, OAuth 2 and OpenID Connect with signed tokens, " +
            "and the permissions the agents decide with."
    }
}

val omittedProblem: String = "A problem of the server carries a code like an error, and the code is all a client reads"

kapi {
    openApi("auth") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/auth.yaml")) }
        packageName = "com.davils.kortex.addon.authservice.api"
        apiName = "Auth"
        acknowledge("codegen.media-type.omitted", omittedProblem)
        acknowledge("codegen.schema.unchecked", "The service creates the ids, and one that is no UUID names nothing")
        artifacts {
            client = true
            server = true
        }
    }
    openApi("auth-admin") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/auth-admin.yaml")) }
        packageName = "com.davils.kortex.addon.authservice.api.admin"
        apiName = "Admin"
        acknowledge("codegen.media-type.omitted", omittedProblem)
        acknowledge("codegen.schema.unchecked", "The service creates the ids, and one that is no UUID names nothing")
        artifacts {
            client = true
            server = true
        }
    }
    openApi("oauth") {
        compatibility { baseline.set(layout.projectDirectory.file("src/main/openapi/baseline/oauth.yaml")) }
        packageName = "com.davils.kortex.addon.authservice.api.oauth"
        apiName = "OAuth"
        artifacts {
            client = false
            server = true
        }
    }
}

dependencies {
    api(project(":kortex-addon:kortex-addon-auth:kortex-addon-auth-guard"))
    api(project(":kortex-addon:kortex-addon-job"))
    api(project(":kortex-addon:kortex-addon-postgres"))
    api(project(":kortex-core"))
    api(project(":kortex-network"))
    api(libs.krypt.keyset)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kourier.smtp)
    implementation(libs.krypt.cose)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.kourier.testing.get()))
    dependencies.add(project.dependencies.create(libs.ktor.client.java.get()))
    dependencies.add(project.dependencies.create(libs.ktor.server.test.host.get()))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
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
    ":kortex-addon:kortex-addon-auth:kortex-addon-auth-guard",
)

tasks.withType<Test>().matching { suite -> suite.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> "$suite:integrationTest" })
}
