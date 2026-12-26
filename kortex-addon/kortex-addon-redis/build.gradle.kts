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
        description = "The addon Redis of Kortex on kredis: a client, a cluster or a sentinel over verified " +
            "TLS with commands, publish and subscribe, caches, queues, locks, limiters, scripts " +
            "and the modules of Redis."
    }
}

dependencies {
    api(project(":kortex-core"))
    api(libs.kredis.cache)
    api(libs.kredis.cluster)
    api(libs.kredis.commands)
    api(libs.kredis.core)
    api(libs.kredis.patterns)
    api(libs.kredis.probabilistic)
    api(libs.kredis.pubsub)
    api(libs.kredis.scripting)
    api(libs.kredis.search)
    api(libs.kredis.sentinel)
    api(libs.kredis.serialization)
    api(libs.kredis.timeseries)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.kheck.testing.get()))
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
)

tasks.withType<Test>().matching { suite -> suite.name == "integrationTest" }.configureEach {
    mustRunAfter(precedingSuites.map { suite -> "$suite:integrationTest" })
}
