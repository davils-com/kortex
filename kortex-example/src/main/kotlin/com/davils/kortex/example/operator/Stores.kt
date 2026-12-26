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
import com.davils.kortex.example.AUTH
import com.davils.kortex.example.PAYMENT
import com.davils.krypt.authority.profile.CertificateProfile
import com.davils.krypt.core.RandomSource
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.name.GeneralName

private const val POSTGRES: String = "postgres"
private const val REDIS: String = "redis"
private const val AUTHORITY: String = "store-ca.pem"
private const val PHRASE_BYTES: Int = 32

internal class Stores(private val crypto: Crypto, private val material: Material, private val data: DiskDirectory) {
    suspend fun prepare(fleets: Map<String, FleetPlan>) {
        val root = Root.create(crypto = crypto, name = "kortex example stores")
        listOf(POSTGRES, REDIS).forEach { store ->
            val hosts = listOf(GeneralName.Dns(store), GeneralName.Dns("localhost"))
            val issued = root.issue(name = store, profile = CertificateProfile.TlsServer, hosts = hosts)
            material.issued(directory = store, name = "server", issued = issued)
        }
        data.directory(POSTGRES).ensureExists { ownerOnly() }
        val statements = listOf(PAYMENT, AUTH).flatMap { service ->
            val instances = fleets[service]?.instances.orEmpty()
            instances.forEach { instance -> material.certificate("$instance/$AUTHORITY", root.certificate) }
            database(service, instances)
        }
        material.text(path = "$POSTGRES/admin", text = phrase())
        material.text(path = "$POSTGRES/init/accounts.sql", text = statements.joinToString("") { line -> "$line;\n" })
        receipts(fleets[PAYMENT]?.instances.orEmpty())
    }

    override fun toString(): String = "Stores"

    private suspend fun database(service: String, instances: List<String>): List<String> {
        val phrases = mapOf(POSTGRES to phrase(), "postgres-owner" to phrase())
        shared(instances, phrases)
        return listOf(
            "create role ${service}_owner login password '${phrases["postgres-owner"]}'",
            "create role $service login password '${phrases[POSTGRES]}'",
            "create database $service owner ${service}_owner",
        )
    }

    private suspend fun receipts(instances: List<String>) {
        val phrase = phrase()
        shared(instances, mapOf(REDIS to phrase))
        val users = listOf(
            "user default off",
            "user payment on >$phrase ~* &* +@all -@admin -@dangerous",
        )
        material.text(path = "$REDIS/users.acl", text = users.joinToString(separator = "\n", postfix = "\n"))
    }

    private suspend fun shared(instances: List<String>, phrases: Map<String, String>) {
        instances.forEach { instance ->
            phrases.forEach { (name, phrase) -> material.text(path = "$instance/$name", text = phrase) }
        }
    }

    private fun phrase(): String = RandomSource.Secure.bytes(PHRASE_BYTES).toHexString()
}
