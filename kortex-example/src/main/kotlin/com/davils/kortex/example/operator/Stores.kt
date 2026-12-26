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

package com.davils.kortex.example.operator

import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.ensureExists
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.RandomSource
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.name.GeneralName

private const val POSTGRES: String = "postgres"
private const val REDIS: String = "redis"
private const val AUTHORITY: String = "store-ca.pem"
private const val PHRASE_BYTES: Int = 32

internal class Stores(private val crypto: Crypto, private val material: Material, private val data: DiskDirectory) {
    suspend fun prepare(instances: List<String>) {
        val root = Root.create(crypto = crypto, name = "kortex example stores")
        listOf(POSTGRES, REDIS).forEach { store ->
            val hosts = listOf(GeneralName.Dns(store), GeneralName.Dns("localhost"))
            val issued = root.issue(name = store, profile = CertificateProfile.TlsServer, hosts = hosts)
            material.issued(directory = store, name = "server", issued = issued)
        }
        data.directory(POSTGRES).ensureExists { ownerOnly() }
        val phrases = listOf(POSTGRES, "postgres-owner", REDIS).associateWith { phrase() }
        accounts(phrases)
        instances.forEach { instance ->
            material.certificate("$instance/$AUTHORITY", root.certificate)
            phrases.forEach { (name, phrase) -> material.text(path = "$instance/$name", text = phrase) }
        }
    }

    override fun toString(): String = "Stores"

    private suspend fun accounts(phrases: Map<String, String>) {
        val statements = listOf(
            "create role payment_owner login password '${phrases["postgres-owner"]}'",
            "create role payment login password '${phrases[POSTGRES]}'",
            "create database payment owner payment_owner",
        )
        material.text(path = "$POSTGRES/admin", text = phrase())
        val script = statements.joinToString(separator = "") { statement -> "$statement;\n" }
        material.text(path = "$POSTGRES/init/accounts.sql", text = script)
        val users = listOf(
            "user default off",
            "user payment on >${phrases[REDIS]} ~* &* +@all -@admin -@dangerous",
        )
        material.text(path = "$REDIS/users.acl", text = users.joinToString(separator = "\n", postfix = "\n"))
    }

    private fun phrase(): String = RandomSource.Secure.bytes(PHRASE_BYTES).toHexString()
}
