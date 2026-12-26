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
        description = "The core of Kortex: the entry point of a service on a host of Kaddon with its coordinated " +
            "shutdown and failure handling, the addons for the container of kontext, the logging through kheck, the " +
            "process and the feature flags, the extension points addons meet at, the configuration through sections " +
            "of konfig and the launch of a service from files, profiles, the environment and the command line."
    }
}

dependencies {
    constraints {
        api(libs.kaml.core)
        api(libs.konnect.core)
        api(libs.konnect.internet.protocol)
        api(libs.kotlinx.datetime)
    }
    api(libs.kore.core)
    api(libs.kaddon.core)
    api(libs.knot.shutdown)
    api(libs.knot.failure)
    api(libs.konfig.core)
    api(libs.konfig.store)
    implementation(libs.konfig.catalog)
    implementation(libs.katalog.local)
    api(libs.katalog.core)
    api(libs.konfetti.core)
    api(libs.kollect.core)
    api(libs.kore.kheck)
    api(libs.kheck.core)
    api(libs.kontext.core)
    api(libs.krypt.tls)
    api(libs.krypt.spiffe)
    api(libs.krypt.keystore)
    api(libs.kotlinx.coroutines.core)
}

val testConfigurations: Set<String> = setOf("unitTestImplementation", "integrationTestImplementation")

configurations.matching { configuration -> configuration.name in testConfigurations }.configureEach {
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-testing")))
    dependencies.add(project.dependencies.project(mapOf("path" to ":kortex-fixture")))
    dependencies.add(project.dependencies.create(libs.kotlinx.coroutines.test.get()))
    dependencies.add(project.dependencies.create(libs.konfetti.testing.get()))
    dependencies.add(project.dependencies.create(libs.knot.testing.get()))
    dependencies.add(project.dependencies.create(libs.kaddon.testing.get()))
    dependencies.add(project.dependencies.create(libs.kheck.testing.get()))
    dependencies.add(project.dependencies.create(libs.kontext.testing.get()))
}
