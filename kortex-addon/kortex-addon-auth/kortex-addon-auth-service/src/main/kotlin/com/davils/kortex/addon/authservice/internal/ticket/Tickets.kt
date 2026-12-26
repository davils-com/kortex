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

package com.davils.kortex.addon.authservice.internal.ticket

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val DIGEST: String = "digest"
private const val PURPOSE: String = "purpose"
private const val ACCOUNT: String = "account"
private const val SUBJECT: String = "subject"
private const val VALID: String =
    "tenant = :tenant and digest = :digest and purpose = :purpose and expires_at > :at"

internal class Tickets(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun issue(ticket: Ticket, digest: ByteString, at: Instant, expiresAt: Instant) {
        val issued = statement(
            "insert into kortex_auth.tickets (tenant, digest, account, purpose, subject, created_at, expires_at) " +
                "values (:tenant, :digest, :account, :purpose, :subject, :at, :expires)",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            uuid(name = ACCOUNT, value = ticket.account)
            text(name = PURPOSE, value = ticket.purpose.stored)
            text(name = SUBJECT, value = ticket.subject)
            instant(name = "at", value = at)
            instant(name = "expires", value = expiresAt)
        }
        with(transaction) { execute(issued).bind() }
    }

    suspend fun peek(digest: ByteString, purpose: TicketPurpose, at: Instant): Ticket? = found(
        sql = "select account, subject from kortex_auth.tickets where $VALID",
        digest = digest,
        purpose = purpose,
        at = at,
    )

    suspend fun redeem(digest: ByteString, purpose: TicketPurpose, at: Instant): Ticket? = found(
        sql = "delete from kortex_auth.tickets where $VALID returning account, subject",
        digest = digest,
        purpose = purpose,
        at = at,
    )

    private suspend fun found(sql: String, digest: ByteString, purpose: TicketPurpose, at: Instant): Ticket? {
        val redeemed = statement(sql) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            text(name = PURPOSE, value = purpose.stored)
            instant(name = "at", value = at)
        }
        return with(transaction) {
            single(redeemed) { row ->
                val account = row.getOrNull(ACCOUNT, SqlType.Uuid)
                Ticket(purpose = purpose, account = account, subject = row.getOrNull(SUBJECT, SqlType.Text))
            }.bind()
        }
    }

    suspend fun revoke(account: Uuid, purpose: TicketPurpose) {
        val revoked = statement(
            "delete from kortex_auth.tickets where tenant = :tenant and account = :account and purpose = :purpose",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = PURPOSE, value = purpose.stored)
        }
        with(transaction) { execute(revoked).bind() }
    }
}
