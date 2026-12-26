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

package com.davils.kortex.example.payment

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.PostgresSession
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.outbox.OutboxMessage
import kotlinx.serialization.json.Json

private const val COLUMNS: String = "entry, amount, currency, debtor, creditor, booked_at"
private const val BOOKING: String =
    "insert into booking (key, amount, currency, debtor, creditor) " +
        "values (:key, :amount, :currency, :debtor, :creditor) returning $COLUMNS"
private const val QUESTION: String = "select $COLUMNS from booking where key = :key"
private const val KEY: String = "key"

internal class DatabaseLedger(private val session: PostgresSession) : Ledger {
    override suspend fun book(key: String, order: PaymentOrder): Entry {
        val outbox = checkNotNull(session.outbox) { "The outbox is switched off" }
        val booking = statement(BOOKING) {
            text(name = KEY, value = key)
            long(name = "amount", value = order.amount)
            text(name = "currency", value = order.currency)
            text(name = "debtor", value = order.debtor)
            text(name = "creditor", value = order.creditor)
        }
        val booked = session.database.transaction {
            val entry = checkNotNull(single(booking, ::entryOf).bind())
            outbox.enqueue(this, messageOf(key, entry)).bind()
            entry
        }
        return booked.orThrow()
    }

    override suspend fun find(key: String): Entry? {
        val question = statement(QUESTION) { text(name = KEY, value = key) }
        val found = session.database.transaction { single(question, ::entryOf).bind() }
        return found.orThrow()
    }

    override fun toString(): String = "DatabaseLedger($session)"

    private fun messageOf(key: String, entry: Entry): OutboxMessage {
        val booking = PaymentBooking(key = key, order = entry.order, entry = entry.id, bookedAt = entry.bookedAt)
        val payload = Json.encodeToString(booking).encodeToByteArray()
        return OutboxMessage(topic = TOPIC, key = key, payload = payload)
    }

    private fun entryOf(row: Row): Entry {
        val order = PaymentOrder(
            amount = row["amount", SqlType.Int8],
            currency = row["currency", SqlType.Text],
            debtor = row["debtor", SqlType.Text],
            creditor = row["creditor", SqlType.Text],
        )
        val id = row["entry", SqlType.Uuid]
        return Entry(id = id.toString(), order = order, bookedAt = row["booked_at", SqlType.Timestamptz])
    }

    private fun <T> Outcome<T, DatabaseFailure>.orThrow(): T = when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> error("The ledger did not answer: $failure")
    }

    companion object {
        const val TOPIC: String = "payment.booked"
    }
}
