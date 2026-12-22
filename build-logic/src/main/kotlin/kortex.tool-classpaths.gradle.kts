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
    id("kortex.base")
}

val catalog: VersionCatalog = the<VersionCatalogsExtension>().named("libs")
val jacksonFloor: String = catalog.findVersion("tooling-jackson").get().requiredVersion
val bouncyCastleFloor: String = catalog.findVersion("tooling-bouncycastle").get().requiredVersion
val openTelemetryFloor: String = catalog.findVersion("tooling-opentelemetry").get().requiredVersion
val guavaFloor: String = catalog.findVersion("tooling-guava").get().requiredVersion
val lz4Version: String = catalog.findVersion("tooling-lz4").get().requiredVersion
val detektClasspaths: Set<String> = setOf("detekt", "detektPlugins")

kreate {
    project {
        toolClasspaths {
            floor("com.fasterxml.jackson", jacksonFloor) {
                exclude("jackson-annotations")
            }
            floor("org.bouncycastle", bouncyCastleFloor)
            floor("io.opentelemetry", openTelemetryFloor)
            floor("com.google.guava", guavaFloor) {
                exclude("failureaccess")
                exclude("listenablefuture")
            }
        }
    }
}

configurations.matching { configuration -> configuration.name in detektClasspaths }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("org.lz4:lz4-java"))
            .using(module("at.yawk.lz4:lz4-java:$lz4Version"))
            .because("lz4-java moved to at.yawk.lz4, where its vulnerabilities are fixed")
    }
}
