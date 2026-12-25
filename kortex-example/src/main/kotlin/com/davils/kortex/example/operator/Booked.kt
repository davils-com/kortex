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

import com.davils.kortex.example.payment.api.model.PaymentError
import com.davils.kortex.example.payment.api.operation.PaymentBookResult

private const val UNDECIDED: String = "may be booked, repeat it under the same key"
private const val REFUSED: String = "not booked"

private const val UNRESOLVED: String = "may be booked, do not repeat it under another key"
private const val UNRESOLVED_CODE: String = "unresolved"

private fun conflictOf(error: PaymentError): String {
    val verdict = UNRESOLVED.takeIf { error.code == UNRESOLVED_CODE } ?: REFUSED
    return "$verdict, ${error.message}"
}

internal fun Notes.booking(key: String, result: PaymentBookResult) {
    val verdict = when (result) {
        is PaymentBookResult.Ok -> return note("$key booked as ${result.body.entry} at ${result.body.bookedAt}")
        is PaymentBookResult.UnprocessableContent -> "$REFUSED, ${result.body.message}"
        is PaymentBookResult.Conflict -> conflictOf(result.body)
        is PaymentBookResult.ServiceUnavailable -> result.body.message
        is PaymentBookResult.Failed, is PaymentBookResult.Malformed, is PaymentBookResult.Unexpected -> UNDECIDED
    }
    refuse("$key: $verdict: ${result.javaClass.simpleName}")
}
