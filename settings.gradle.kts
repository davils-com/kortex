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

@file:Suppress("UnstableApiUsage")

pluginManagement {
    includeBuild("build-logic")

    repositories {
        val davilsReleases = maven("https://repo.davils.com/releases") {
            name = "DavilsReleases"
            mavenContent {
                releasesOnly()
            }
        }

        val davilsSnapshots = maven("https://repo.davils.com/snapshots") {
            name = "DavilsSnapshots"
            mavenContent {
                snapshotsOnly()
            }
        }

        exclusiveContent {
            forRepositories(davilsReleases, davilsSnapshots)

            filter {
                includeGroupAndSubgroups("com.davils")
            }
        }

        exclusiveContent {
            forRepository {
                gradlePluginPortal()
            }

            filter {
                includeModule("org.jetbrains.kotlinx", "kotlinx-benchmark-plugin")
                includeModule("io.kotest", "kotest-framework-plugin-gradle")
            }
        }

        mavenCentral()
    }
}

plugins {
    id("com.davils.kreate.settings") version "5.12.0"
}

pluginManagement.repositories {
    kreateSettings.localRepository(this)
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS

    repositories {
        val davilsReleases = maven("https://repo.davils.com/releases") {
            name = "DavilsReleases"
            mavenContent {
                releasesOnly()
            }
        }

        val davilsSnapshots = maven("https://repo.davils.com/snapshots") {
            name = "DavilsSnapshots"
            mavenContent {
                snapshotsOnly()
            }
        }

        val kreateLocal = kreateSettings.localRepository(this)

        exclusiveContent {
            forRepositories(*listOfNotNull(davilsReleases, davilsSnapshots, kreateLocal).toTypedArray())

            filter {
                includeGroupAndSubgroups("com.davils")
            }
        }

        mavenCentral()
    }
}

rootProject.name = "kortex"
include(":kortex-core")
include(":kortex-server")
include(":kortex-client")
include(":kortex-authority")
include(":kortex-control-plane")
include(":kortex-agent")
include(":kortex-benchmark")
include(":kortex-testing")
include(":kortex-etcd")
include(":kortex-application")
include(":kortex-fixture")
include(":kortex-bom")

listOf("postgres", "redis", "kron").forEach { plugin ->
    include(":kortex-plugin-$plugin")
    project(":kortex-plugin-$plugin").projectDir = file("kortex-plugin/kortex-plugin-$plugin")
}
