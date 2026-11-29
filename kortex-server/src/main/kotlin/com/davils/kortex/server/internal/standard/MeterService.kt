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

package com.davils.kortex.server.internal.standard

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.exposition.Exposition
import com.davils.kollect.core.exposition.ExpositionFormat
import com.davils.kollect.core.exposition.ExpositionResult
import com.davils.kollect.core.exposition.exposition
import com.davils.kortex.server.system.operation.SystemMetricsResponse
import com.davils.kortex.server.system.server.SystemMetricsService
import kotlinx.coroutines.Deferred
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

internal class MeterService(
    private val meters: Deferred<MeterRegistry>,
    private val writer: Exposition = exposition(),
) : SystemMetricsService {
    override suspend fun metrics(): SystemMetricsResponse {
        val snapshot = meters.await().snapshot()
        return when (val written = writer.write(ExpositionFormat.PrometheusText, snapshot)) {
            is ExpositionResult.Written -> SystemMetricsResponse.Ok(ByteString(written.payload.copyBytes()))
            is ExpositionResult.Refused -> SystemMetricsResponse.ServiceUnavailable(refusalOf(written.limit))
        }
    }

    private fun refusalOf(limit: String): ByteString = ("The meters exceed the limit " + limit).encodeToByteString()
}
