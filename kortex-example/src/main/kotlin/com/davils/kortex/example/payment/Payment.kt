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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.agent.Agent
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.example.AI
import com.davils.kortex.example.PAYMENT
import com.davils.kortex.example.agent.AgentRole
import com.davils.kortex.example.ai.api.client.AiAssessmentsClient
import com.davils.kortex.example.payment.api.server.PaymentPaymentsRoutes
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import kotlinx.coroutines.CompletableDeferred

internal fun paymentRole(ledger: Ledger = LocalLedger()): AgentRole = AgentRole(PAYMENT) { install(payment(ledger)) }

internal fun payment(ledger: Ledger): Addon<UnconfiguredBuilder, Unconfigured, Bookings> =
    createAddon(id = "com.davils.kortex.example.payment") {
        requires(Server)
        requires(Agent)
        val clients = requires(Clients)
        val extensions = serviceExtensions()
        val instance = host.instance.toString()
        val opened = CompletableDeferred<Bookings>()
        val routes = PaymentPaymentsRoutes(PaymentsApi { opened.await() })
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), listOf(routes)))
        stop { bookings -> bookings.finish() }
        start {
            val points = extensions.get()
            val bookings = Bookings(
                instance = instance,
                ledger = ledger,
                risks = assessedBy(AiAssessmentsClient(clients.get().api(AI))),
                scope = scope,
                coordination = { points.coordination },
            )
            opened.complete(bookings)
            bookings
        }
    }
