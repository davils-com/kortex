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
import com.davils.kollect.core.health.Impact
import com.davils.kortex.addon.authguard.AuthGuard
import com.davils.kortex.addon.authguard.AuthGuardSection
import com.davils.kortex.addon.authguard.permission.AttributeKind
import com.davils.kortex.addon.config.Config
import com.davils.kortex.addon.config.ConfigSection
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.filesystem.FileSystemSection
import com.davils.kortex.addon.job.JobDefinitions
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.addon.job.JobsSection
import com.davils.kortex.addon.postgres.OutboxPublishers
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kortex.addon.postgres.PostgresSection
import com.davils.kortex.addon.redis.Redis
import com.davils.kortex.addon.redis.RedisSection
import com.davils.kortex.agent.Agent
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.example.AI
import com.davils.kortex.example.PAYMENT
import com.davils.kortex.example.agent.AgentRole
import com.davils.kortex.example.ai.api.client.AiAssessmentsClient
import com.davils.kortex.example.payment.api.model.PaymentBooking
import com.davils.kortex.example.payment.api.server.PaymentPaymentsRoutes
import com.davils.kortex.example.payment.checkout.api.server.CheckoutCheckoutRoutes
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.enrollment.EnrollmentSection
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kostgres.outbox.Delivery
import com.davils.kostgres.outbox.Publisher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json

internal fun paymentRole(): AgentRole = AgentRole(
    name = PAYMENT,
    sections = listOf(FileSystemSection, ConfigSection, PostgresSection, RedisSection, JobsSection, AuthGuardSection),
) { settings ->
    install(FileSystem, settings[FileSystemSection])
    install(Config, settings[ConfigSection]) {
        follow(settings = settings, except = setOf(EnrollmentSection))
    }
    install(Postgres, settings[PostgresSection])
    install(Redis, settings[RedisSection]) { impact = Impact.Degrading }
    install(AuthGuard, settings[AuthGuardSection]) {
        impact = Impact.Degrading
        permissions {
            permission(PAY) {
                title = "Pay from the own account"
                attribute(AMOUNT, AttributeKind.Number)
            }
        }
    }
    install(payment)
    install(Jobs, settings[JobsSection]) { uses(Postgres) }
}

internal val payment: Addon<UnconfiguredBuilder, Unconfigured, Bookings> =
    createAddon(id = "com.davils.kortex.example.payment") {
        requires(Server)
        requires(Agent)
        val clients = requires(Clients)
        val postgres = requires(Postgres)
        val redis = requires(Redis)
        val guard = requires(AuthGuard)
        val extensions = serviceExtensions()
        val instance = host.instance.toString()
        val opened = CompletableDeferred<Bookings>()
        val receipts = CompletableDeferred<Receipts>()
        val routes = PaymentPaymentsRoutes(PaymentsApi { opened.await() })
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), listOf(routes)))
        val checkout = CheckoutCheckoutRoutes(CheckoutApi(guard = { guard.get() }, bookings = { opened.await() }))
        extend(Routes, RouteContribution(setOf(Exposure.Public), listOf(checkout)))
        extend(OutboxPublishers, Publisher { delivery -> receipts.await().keep(bookingOf(delivery)) })
        extend(JobDefinitions, closing)
        stop { bookings -> bookings.finish() }
        start {
            val points = extensions.get()
            val cached = CachedReceipts(redis.get().cache("receipts"))
            val bookings = Bookings(
                instance = instance,
                ledger = DatabaseLedger(postgres.get()),
                receipts = cached,
                risks = assessedBy(AiAssessmentsClient(clients.get().api(AI))),
                scope = scope,
                coordination = { points.coordination },
            )
            receipts.complete(cached)
            opened.complete(bookings)
            bookings
        }
    }

private fun bookingOf(delivery: Delivery): PaymentBooking =
    Json.decodeFromString<PaymentBooking>(delivery.message.payload.decodeToString())
