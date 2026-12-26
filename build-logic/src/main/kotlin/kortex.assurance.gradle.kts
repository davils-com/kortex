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

import com.davils.kreate.assurance.ReportFormat
import com.davils.kreate.assurance.Severity
import java.time.Duration

plugins {
    id("kortex.base")
}

val isRoot: Boolean = path == ":"
val etcdProjects: Set<String> = setOf("kortex-control-plane", "kortex-fixture", "kortex-benchmark", "kortex-example")
val hasEtcd: Boolean = name in etcdProjects
val postgresProjects: Set<String> = setOf("kortex-addon-postgres", "kortex-addon-auth-service", "kortex-example")
val hasPostgres: Boolean = name in postgresProjects
val redisProjects: Set<String> = setOf("kortex-addon-redis", "kortex-example")
val hasRedis: Boolean = name in redisProjects

kreate {
    assurance {
        enabled = true
        runOnCheck = true
        reportOnly = false
        failOn = Severity.UNKNOWN
        minSeverity = Severity.UNKNOWN
        forbidIgnoreOf = setOf(Severity.CRITICAL)
        internalGroups = setOf("com.davils")
        maxAdvisoryAge = Duration.ofDays(1)
        reuseVerdictFor = Duration.ofHours(1)

        ignore("LOW_SCORECARD") {
            reason = "JetBrains' nullability annotations, which kotlinx-coroutines brings along, carry no runtime code."
            module = "org.jetbrains:annotations"
            expires = "2027-05-16"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-11-28. The score of netty-common comes from NetUtil, which " +
                "reads the backlog limit of the operating system when it loads, from NativeLibraryUtil, the raw " +
                "sockets of the old blocking transport and addresses in its texts. kortex-network excludes every " +
                "native transport, so Netty runs on NIO and loads no native library, and never uses the blocking " +
                "transport; the read of the backlog limit is Netty's own and the one access to the system Kortex " +
                "accepts through it."
            module = "io.netty:netty-common"
            expires = "2027-05-28"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-11-28. The score of netty-handler comes from the generator " +
                "of self-signed certificates that runs keytool and from addresses in its texts. Kortex terminates " +
                "TLS only with an SSLEngine of krypt and never calls the generator."
            module = "io.netty:netty-handler"
            expires = "2027-05-28"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-12-01. grpc-netty-shaded is the transport of kvant, the " +
                "etcd client through which the control plane reaches etcd; its score of 75 comes from the Netty it shades. " +
                "kvant gives every client its own event loop group and never loads a native transport, and a " +
                "second gRPC implementation for etcd would carry more risk than this one."
            module = "io.grpc:grpc-netty-shaded"
            expires = "2027-05-31"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-12-01. Guava is a dependency of grpc-java, the transport " +
                "of kvant, through which the control plane reaches etcd; Kvant accepted the same score for the same " +
                "reason. Kortex calls no API of Guava itself."
            module = "com.google.guava:guava"
            expires = "2027-05-31"
        }

        ignore("LOW_SCORECARD") {
            reason = "PerfMark is the tracing API of grpc-java; without an agent its calls do nothing."
            module = "io.perfmark:perfmark-api"
            expires = "2027-05-31"
        }

        ignore("LOW_SCORECARD") {
            reason = "Annotations of the Checker Framework that the driver of Postgres behind kostgres brings along; " +
                "they carry no runtime code."
            module = "org.checkerframework:checker-qual"
            expires = "2027-06-20"
        }

        ignore("RISK_SCORE") {
            reason = "Approved by the maintainer on 2026-12-26. Flyway runs the migrations of kostgres behind the " +
                "addon Postgres. The score of flyway-core comes from a runner of external processes, a helper that " +
                "deserializes license data, a method that adds jars to the class path and addresses in its texts. " +
                "Nothing in flyway-core 13.15.0 calls the first three, and kostgres uses only the API of Flyway."
            module = "org.flywaydb:flyway-core"
            expires = "2027-06-20"
        }

        ignore("SUSPICIOUS_VERSION") {
            reason = "Guava publishes this empty artifact on purpose, so that listenablefuture never lands twice on " +
                "a classpath."
            module = "com.google.guava:listenablefuture"
            expires = "2027-05-31"
        }

        baseline {
            maxSeverity = Severity.LOW
            failOnStale = true
        }

        advisories {
            enabled = true
        }

        inspection {
            enabled = true
            failOnRisk = true
        }

        trust {
            enabled = true
            includeBuildscript = true
        }

        confusion {
            enabled = true
            includeBuildscript = true
        }

        dependencyPolicy {
            enabled = true
            forbidDynamicVersions = true
            forbidChangingVersions = true
            requireLocking = true
            requireVerification = true
            allowedRepositoryHosts = setOf("repo.maven.apache.org", "plugins.gradle.org", "repo.davils.com")
            checkOutdated = true
            maxMajorBehind = 0

            if (!hasEtcd) {
                deny("com.davils:kvant-core", "Only the control plane reaches etcd; every other service asks its API.")
                deny("io.grpc:*", "gRPC is the transport of etcd, which only the control plane reaches.")
            }
            if (!hasPostgres) {
                deny("com.davils:kostgres-core", "Only the addon Postgres reaches a database.")
                deny("org.postgresql:*", "The driver of Postgres belongs to kostgres, behind the addon Postgres.")
                deny("com.zaxxer:*", "The pool of Postgres belongs to kostgres, behind the addon Postgres.")
                deny("org.flywaydb:*", "The migrations of Postgres belong to kostgres, behind the addon Postgres.")
                deny("org.jetbrains.exposed:*", "Exposed is reached through kostgres, behind the addon Postgres.")
            }
            if (!hasRedis) deny("com.davils:kredis-core", "Only the addon Redis reaches Redis.")
        }

        workspace {
            enabled = true
            alignVersions = true
        }

        aggregate {
            enabled = isRoot
            members = setOf(
                ":",
            )
        }

        reports {
            formats = ReportFormat.entries.toSet()
            ingestQuality = true
        }
    }
}
