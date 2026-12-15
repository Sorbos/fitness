package com.sorbos.fitness.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.sorbos.fitness.domain.DayHealth
import com.sorbos.fitness.domain.Recovery
import com.sorbos.fitness.domain.SleepSpan
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

enum class HealthStatus {
    /** No Health Connect on this phone (or this Android version). */
    UNAVAILABLE,

    /** Health Connect is installed but too old. */
    NEEDS_UPDATE,

    /** Available, but the app has none of its permissions yet. */
    NOT_CONNECTED,
    CONNECTED,
}

/** Where recovery data comes from. Health Connect on the phone; a fake in tests. */
interface HealthSource {
    /** Read permissions the app asks for. */
    val permissions: Set<String>

    suspend fun status(): HealthStatus

    /** One row per day in [from]..[to] that has any data. Types the user didn't allow are left empty. */
    suspend fun readDays(from: LocalDate, to: LocalDate, zone: ZoneId): List<DayHealth>
}

class HealthConnectSource(private val context: Context) : HealthSource {
    private val types: List<KClass<out Record>> = listOf(
        SleepSessionRecord::class,
        RestingHeartRateRecord::class,
        HeartRateVariabilityRmssdRecord::class,
        StepsRecord::class,
    )

    override val permissions: Set<String> = types.map { HealthPermission.getReadPermission(it) }.toSet()

    private fun client(): HealthConnectClient? =
        if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }

    override suspend fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> {
            val granted = HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
            if (granted.any { it in permissions }) HealthStatus.CONNECTED else HealthStatus.NOT_CONNECTED
        }
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NEEDS_UPDATE
        else -> HealthStatus.UNAVAILABLE
    }

    override suspend fun readDays(from: LocalDate, to: LocalDate, zone: ZoneId): List<DayHealth> {
        val client = client() ?: return emptyList()
        val granted = client.permissionController.getGrantedPermissions()
        fun allowed(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        val start = from.atStartOfDay(zone).toInstant()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant()

        suspend fun <T : Record> read(type: KClass<T>, filter: TimeRangeFilter): List<T> {
            if (!allowed(type)) return emptyList()
            val out = mutableListOf<T>()
            var token: String? = null
            do {
                val page = client.readRecords(ReadRecordsRequest(type, filter, pageToken = token))
                out += page.records
                token = page.pageToken
            } while (token != null)
            return out
        }

        // A night that ends on [from] started the evening before.
        val sleep = read(SleepSessionRecord::class, TimeRangeFilter.between(start.minusSeconds(86_400), end))
            .map { r ->
                SleepSpan(
                    r.startTime,
                    r.endTime,
                    r.stages.filter { it.stage in AWAKE_STAGES }.map { it.startTime to it.endTime },
                )
            }
        val sleepByDay = Recovery.sleepByDay(sleep, zone).filterKeys { it in from..to }

        val rhr = read(RestingHeartRateRecord::class, TimeRangeFilter.between(start, end))
            .sortedBy { it.time }
            .associate { it.time.atZone(zone).toLocalDate() to it.beatsPerMinute.toInt() } // latest of the day wins

        val hrv = read(HeartRateVariabilityRmssdRecord::class, TimeRangeFilter.between(start, end))
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .mapValues { (_, l) -> l.map { it.heartRateVariabilityMillis }.average() }

        // Aggregation de-duplicates steps that several apps recorded.
        val steps = if (!allowed(StepsRecord::class)) {
            emptyMap()
        } else {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                ),
            ).mapNotNull { g -> g.result[StepsRecord.COUNT_TOTAL]?.let { g.startTime.toLocalDate() to it } }.toMap()
        }

        return Recovery.combine(sleepByDay, rhr, hrv, steps)
    }

    companion object {
        private val AWAKE_STAGES = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )
    }
}
