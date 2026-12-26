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

import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.model.PaymentOrder

internal sealed interface Standing {
    data object Free : Standing

    class Begun(val order: PaymentOrder) : Standing {
        override fun toString(): String = "Begun"
    }

    class Booked(val booking: PaymentBooking) : Standing {
        override fun toString(): String = "Booked"
    }

    class Unread(val failure: BookingFailure) : Standing {
        override fun toString(): String = "Unread($failure)"
    }
}
