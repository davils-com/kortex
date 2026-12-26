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

package com.davils.kortex.fixture.server

import com.github.dockerjava.api.model.Volume
import org.testcontainers.containers.BindMode
import org.testcontainers.containers.ExecConfig
import org.testcontainers.containers.GenericContainer
import org.testcontainers.images.builder.Transferable
import java.net.ServerSocket

internal class RestorableMember(private val create: (String) -> GenericContainer<*>) : AutoCloseable {
    private val port: Int = ServerSocket(0).use { socket -> socket.localPort }
    val first: GenericContainer<*> = containerOf(ORIGINAL)
    private var second: GenericContainer<*>? = null

    val endpoints: List<String> = listOf("https://localhost:$port")

    fun restore(backup: ByteArray, options: List<String>) {
        check(second == null) { "A member is restored once" }
        first.copyFileToContainer(Transferable.of(backup), BACKUP)
        val command = listOf("etcdutl", "snapshot", "restore", BACKUP, "--data-dir=$RESTORED") + options
        val execution = ExecConfig.builder()
        val result = first.execInContainer(execution.command(command.toTypedArray()).build())
        check(result.exitCode == 0) { result.stderr }
        val killing = first.dockerClient.killContainerCmd(first.containerId)
        killing.exec()
        val restored = containerOf(RESTORED)
        restored.withVolumesFrom(first, BindMode.READ_WRITE)
        second = restored
        restored.start()
    }

    override fun close() {
        listOfNotNull(second, first).forEach(GenericContainer<*>::stop)
    }

    private fun containerOf(directory: String): GenericContainer<*> {
        val container = create(directory)
        container.portBindings = listOf("$port:${EtcdMembers.CLIENT_PORT}")
        container.withCreateContainerCmdModifier { command ->
            val _ = command.withVolumes(Volume(SHARED))
        }
        return container
    }

    companion object {
        const val ORIGINAL: String = "/var/lib/etcd"
        private const val SHARED: String = "/restore"
        private const val BACKUP: String = "$SHARED/backup.db"
        private const val RESTORED: String = "$SHARED/data"
    }
}
