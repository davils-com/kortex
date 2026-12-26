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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.filesystem

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.filesystem.internal.MountHealth
import com.davils.kortex.addon.filesystem.internal.log
import com.davils.kortex.addon.filesystem.internal.opened
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import kotlinx.coroutines.CompletableDeferred
import com.davils.katalog.core.FileSystem as KatalogFileSystem

private const val ID: String = "com.davils.kortex.filesystem"

/**
 * The file system of a service through katalog: the directories its configuration names, each under a scheme of its
 * own, confined, bounded, read-only unless its mount says otherwise and reached with the meters, the tracer and the
 * events of the context. The instance is the [KatalogFileSystem] of katalog, and an addon that reads files requires
 * this one instead of reaching the disk itself.
 *
 * ```kotlin
 * val files = addons[FileSystem]
 * files.readText(Path.parse("exports://2026/report.csv"))
 * ```
 *
 * The start fails closed. It refuses a directory that is missing or is none, one the service cannot read or, for
 * [MountAccess.ReadWrite], cannot write, one that more may write to than its [MountWriters] say, one whose links may
 * leave it, one that holds the key material of `--secrets` or lies in it, also behind a link, and two directories of
 * which one lies in the other while one of them may be written. Where the system does not tell who may write to a
 * directory, such as on Windows, the addon says so once in the log. Who owns a directory is not checked: its owner may
 * always write to it.
 *
 * What happens inside the mounts is in the log of the addon, on the event bus and in the meters `katalog.*`; a read
 * that fails, also one that tried to leave its mount, is only in its result, because katalog 2.0 does not report it.
 * The addon closes after every addon that requires it has stopped. A mount that cannot be reached any more, such as a
 * network volume that is gone, makes the health indicator `Down`; a watcher that failed makes it `Degraded`.
 *
 * @since 1.0.0
 */
public val FileSystem: Addon<FileSystemBuilder, FileSystemConfiguration, KatalogFileSystem> =
    createAddon(id = ID, configuration = ::FileSystemBuilder) {
        val settings = configuration
        val files = CompletableDeferred<KatalogFileSystem>()
        val indicator = MountHealth(files)
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = indicator, impact = settings.impact),
        )
        extend(EventLogs, EventLog(MountEvent.TOPIC) { event -> log(event) })
        val announced = HeldEvents(MountEvent.TOPIC)
        stop { instance -> instance.close() }
        started { announced.follow(this) }
        start {
            explained {
                val opened = opened(settings, announced)
                files.complete(opened)
                opened
            }
        }
    }
