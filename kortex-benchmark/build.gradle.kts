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
    id("kortex.benchmark")
}

kreate {
    project {
        description = "Throughput benchmarks of Kortex, measured with JMH on the JVM: reads and writes of the " +
            "registry of the control plane on the etcd in memory, and round trips of a call between two services " +
            "over mutual TLS and over IPC. Never published."
    }
}

dependencies {
    constraints {
        implementation(libs.jetbrains.annotations)
    }
}

val benchmarkDependencies: List<String> = listOf(
    ":kortex-core",
    ":kortex-server",
    ":kortex-client",
    ":kortex-etcd",
    ":kortex-control-plane",
    ":kortex-fixture",
)

configurations.matching { configuration -> configuration.name == "benchmarksImplementation" }.configureEach {
    benchmarkDependencies.forEach { path -> dependencies.add(project.dependencies.project(mapOf("path" to path))) }
}
