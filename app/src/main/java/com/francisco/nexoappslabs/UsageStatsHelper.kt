package com.francisco.nexoappslabs

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.francisco.nexoappslabs.data.dao.AppUsageSnapshotDao
import com.francisco.nexoappslabs.data.dao.AppUsageDailyDao
import com.francisco.nexoappslabs.data.entity.AppLaunchEntity
import com.francisco.nexoappslabs.data.entity.AppUsageSnapshotEntity
import com.francisco.nexoappslabs.data.entity.AppUsageDailyEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

data class DeviceUsageApp(
    val app: InstalledApp,
    val totalTimeMs: Long,
    val lastTimeUsed: Long,
    val openCount: Int
)

data class RecentUsageEventItem(
    val app: InstalledApp,
    val time: Long,
    val durationMs: Long
)

data class RecentUsedAppFast(
    val app: InstalledApp,
    val lastUsedAt: Long
)

data class DeviceUsageSummary(
    val periodLabel: String,
    val totalUsageMs: Long,
    val previousUsageMs: Long,
    val usageDeltaPercent: Int?,
    val openedAppsCount: Int,
    val backgroundAppsCount: Int,
    val unlockCount: Int,
    val unlocksPerHourText: String,
    val intenseHourLabel: String,
    val intenseHourUsageMs: Long,
    val mostUsedApps: List<DeviceUsageApp>,
    val recentEvents: List<RecentUsageEventItem>,
    val topApp: DeviceUsageApp?,
    val socialUsageMs: Long,
    val productivityUsageMs: Long,
    val unusedApps: List<InstalledApp>,
    val totalOpenCount: Int,
    val averageUsagePerOpenedAppMs: Long,
    val mostOpenedApp: DeviceUsageApp?
)

object UsageStatsHelper {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun getRecentUsedAppsFast(
        context: Context,
        allApps: List<InstalledApp>,
        limit: Int = 4,
        daysBack: Int = 7
    ): List<RecentUsedAppFast> {
        if (!hasUsageStatsPermission(context)) return emptyList()

        val period = getPeriodBounds(daysBack)
        val launchableByPackage = allApps.associateBy { it.packageName }
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usageStatsManager.queryEvents(period.first, period.second)
        val event = UsageEvents.Event()
        val latestByPackage = linkedMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue

            val packageName = event.packageName ?: continue
            if (packageName == context.packageName) continue
            if (packageName !in launchableByPackage) continue

            val current = latestByPackage[packageName]
            if (current == null || event.timeStamp > current) {
                latestByPackage[packageName] = event.timeStamp
            }
        }

        val recentItems = latestByPackage
            .mapNotNull { (packageName, time) ->
                val app = launchableByPackage[packageName] ?: return@mapNotNull null
                RecentUsedAppFast(app = app, lastUsedAt = time)
            }
            .sortedByDescending { it.lastUsedAt }
            .take(limit)

        runCatching {
            val now = System.currentTimeMillis()
            AppUsageSnapshotDao(context).upsertSnapshots(
                recentItems.map { item ->
                    AppUsageSnapshotEntity(
                        packageName = item.app.packageName,
                        appName = item.app.name,
                        lastUsedAt = item.lastUsedAt,
                        source = AppLaunchEntity.SOURCE_FROM_SYSTEM,
                        updatedAt = now
                    )
                }
            )
        }

        return recentItems
    }

    fun buildSummary(context: Context, allApps: List<InstalledApp>, daysBack: Int): DeviceUsageSummary? {
        if (!hasUsageStatsPermission(context)) return null

        val period = getPeriodBounds(daysBack)
        val previousPeriod = getPreviousPeriodBounds(daysBack)
        val launchableByPackage = allApps.associateBy { it.packageName }
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        val usageStats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            period.first,
            period.second
        ).orEmpty()

        val previousUsageStats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            previousPeriod.first,
            previousPeriod.second
        ).orEmpty()

        val apps = aggregateUsageApps(usageStats, launchableByPackage)
        val previousTotal = previousUsageStats.sumOfLaunchableTime(launchableByPackage.keys)
        val events = queryEvents(usageStatsManager, period.first, period.second, launchableByPackage)

        val appsWithOpenCount = apps.map { item ->
            item.copy(openCount = events.foregroundCounts[item.app.packageName] ?: item.openCount)
        }

        val total = appsWithOpenCount.sumOf { it.totalTimeMs }
        val totalOpenCount = events.foregroundCounts.values.sum()
        val averageUsage = if (appsWithOpenCount.isNotEmpty()) total / appsWithOpenCount.size else 0L
        val usedPackages = appsWithOpenCount.map { it.app.packageName }.toSet() + events.foregroundPackages
        val unusedApps = allApps
            .filterNot { it.packageName in usedPackages }
            .sortedBy { it.name.lowercase(Locale.getDefault()) }

        val hourUsage = usageStats
            .filter { it.packageName in launchableByPackage.keys && it.totalTimeInForeground > 0L }
            .groupBy {
                Calendar.getInstance().apply { timeInMillis = it.lastTimeUsed }.get(Calendar.HOUR_OF_DAY)
            }
            .mapValues { (_, values) -> values.sumOf { it.totalTimeInForeground } }

        val intenseHour = hourUsage.maxByOrNull { it.value }
        val unlocksPerHour = if (events.unlockCount > 0 && period.activeHours > 0) {
            "${(events.unlockCount.toDouble() / period.activeHours).roundToInt()} cada hora aprox."
        } else {
            "Sin dato suficiente"
        }

        val delta = if (previousTotal > 0L) {
            (((total - previousTotal).toDouble() / previousTotal.toDouble()) * 100).roundToInt()
        } else null

        val socialMs = appsWithOpenCount.filter { isSocialApp(it.app) }.sumOf { it.totalTimeMs }
        val productivityMs = appsWithOpenCount.filter { isProductivityApp(it.app) }.sumOf { it.totalTimeMs }
        val sortedByUsage = appsWithOpenCount.sortedByDescending { it.totalTimeMs }

        return DeviceUsageSummary(
            periodLabel = when (daysBack) {
                1 -> "Hoy"
                7 -> "7 días"
                else -> "$daysBack días"
            },
            totalUsageMs = total,
            previousUsageMs = previousTotal,
            usageDeltaPercent = delta,
            openedAppsCount = events.foregroundPackages.size,
            backgroundAppsCount = events.backgroundPackages.size,
            unlockCount = events.unlockCount,
            unlocksPerHourText = unlocksPerHour,
            intenseHourLabel = intenseHour?.key?.let { formatHour(it) } ?: "—",
            intenseHourUsageMs = intenseHour?.value ?: 0L,
            mostUsedApps = sortedByUsage.take(5),
            recentEvents = events.recentEvents.take(6),
            topApp = sortedByUsage.firstOrNull(),
            socialUsageMs = socialMs,
            productivityUsageMs = productivityMs,
            unusedApps = unusedApps.take(8),
            totalOpenCount = totalOpenCount,
            averageUsagePerOpenedAppMs = averageUsage,
            mostOpenedApp = appsWithOpenCount.maxByOrNull { it.openCount }
        )
    }


    fun getLastThreeMonthsCurveForApp(
        context: Context,
        app: InstalledApp
    ): UsageCurveResult {
        val days = 90
        val calendar = Calendar.getInstance()
        val currentEnd = endOfDay(calendar.timeInMillis)

        calendar.timeInMillis = currentEnd
        calendar.add(Calendar.DAY_OF_YEAR, -(days - 1))
        val currentStart = startOfDay(calendar.timeInMillis)

        calendar.timeInMillis = currentStart
        calendar.add(Calendar.DAY_OF_YEAR, -days)
        val previousStart = startOfDay(calendar.timeInMillis)
        val previousEnd = currentStart - 1L

        val currentMap: Map<String, Long>
        val previousMap: Map<String, Long>
        val sourceLabel: String
        val valueLabel: String
        val isDuration: Boolean

        if (hasUsageStatsPermission(context)) {
            currentMap = getDailyUsageForApp(context, app, currentStart, currentEnd)
            previousMap = getDailyUsageForApp(context, app, previousStart, previousEnd)
            sourceLabel = "Tiempo real del sistema"
            valueLabel = "Tiempo de uso"
            isDuration = true

            runCatching {
                val dao = AppUsageDailyDao(context)
                val now = System.currentTimeMillis()
                dao.upsertDailyUsage(
                    currentMap.map { (date, value) ->
                        AppUsageDailyEntity(
                            packageName = app.packageName,
                            appName = app.name,
                            usageDate = date,
                            totalUsageMs = value,
                            openCount = 0,
                            source = AppUsageDailyEntity.SOURCE_SYSTEM,
                            updatedAt = now
                        )
                    }
                )
            }
        } else {
            currentMap = com.francisco.nexoappslabs.data.dao.AppLaunchDao(context)
                .getDailyLaunchCounts(app.packageName, currentStart, currentEnd)
            previousMap = com.francisco.nexoappslabs.data.dao.AppLaunchDao(context)
                .getDailyLaunchCounts(app.packageName, previousStart, previousEnd)
            sourceLabel = "Aperturas desde el organizador"
            valueLabel = "Aperturas"
            isDuration = false
        }

        val currentDates = dateKeys(currentStart, currentEnd)
        val previousDates = dateKeys(previousStart, previousEnd)
        val formatter = SimpleDateFormat("dd/MM", Locale.getDefault())

        val points = currentDates.mapIndexed { index, currentDate ->
            val previousDate = previousDates.getOrNull(index)
            UsageCurvePoint(
                label = runCatching {
                    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(currentDate)
                    formatter.format(parsed!!)
                }.getOrDefault(currentDate.substring(5)),
                currentValue = currentMap[currentDate] ?: 0L,
                previousValue = previousDate?.let { previousMap[it] } ?: 0L
            )
        }.trimLeadingEmptyPoints()

        return UsageCurveResult(
            points = points,
            sourceLabel = sourceLabel,
            valueLabel = valueLabel,
            currentTotal = points.sumOf { it.currentValue },
            previousTotal = points.sumOf { it.previousValue },
            isDuration = isDuration
        )
    }

    fun getDailyUsageForApp(
        context: Context,
        app: InstalledApp,
        startMillis: Long,
        endMillis: Long
    ): Map<String, Long> {
        if (!hasUsageStatsPermission(context)) return emptyMap()

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usageStatsManager.queryEvents(startMillis, endMillis)
        val event = UsageEvents.Event()
        val result = linkedMapOf<String, Long>()
        var foregroundStart: Long? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName != app.packageName) continue

            when {
                isForegroundEvent(event) -> {
                    foregroundStart = event.timeStamp.coerceAtLeast(startMillis)
                }

                isBackgroundEvent(event) -> {
                    val start = foregroundStart
                    if (start != null) {
                        addDurationByDay(
                            target = result,
                            startMillis = start,
                            endMillis = event.timeStamp.coerceAtMost(endMillis)
                        )
                        foregroundStart = null
                    }
                }
            }
        }

        foregroundStart?.let { start ->
            addDurationByDay(
                target = result,
                startMillis = start,
                endMillis = System.currentTimeMillis().coerceAtMost(endMillis)
            )
        }

        return result
    }

    private fun isForegroundEvent(event: UsageEvents.Event): Boolean {
        return event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.ACTIVITY_RESUMED)
    }

    private fun isBackgroundEvent(event: UsageEvents.Event): Boolean {
        return event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        event.eventType == UsageEvents.Event.ACTIVITY_PAUSED)
    }

    private fun addDurationByDay(
        target: MutableMap<String, Long>,
        startMillis: Long,
        endMillis: Long
    ) {
        if (endMillis <= startMillis) return

        var cursor = startMillis
        while (cursor < endMillis) {
            val dayEnd = endOfDay(cursor)
            val segmentEnd = minOf(dayEnd, endMillis)
            val key = dateKey(cursor)
            target[key] = (target[key] ?: 0L) + (segmentEnd - cursor)
            cursor = segmentEnd + 1L
        }
    }

    private fun dateKeys(startMillis: Long, endMillis: Long): List<String> {
        val result = mutableListOf<String>()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = startOfDay(startMillis)
        }

        while (calendar.timeInMillis <= endMillis) {
            result.add(dateKey(calendar.timeInMillis))
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        return result
    }

    private fun List<UsageCurvePoint>.trimLeadingEmptyPoints(): List<UsageCurvePoint> {
        val firstDataIndex = indexOfFirst { it.currentValue > 0L || it.previousValue > 0L }
        return if (firstDataIndex <= 0) this else drop(firstDataIndex)
    }

    private fun dateKey(timeMillis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(timeMillis)
    }

    private fun startOfDay(timeMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun endOfDay(timeMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun formatDuration(ms: Long): String {
        val totalMinutes = (ms / 60000L).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours h $minutes min"
            hours > 0 -> "$hours h"
            minutes > 0 -> "$minutes min"
            else -> "0 min"
        }
    }

    fun formatCompactDuration(ms: Long): String {
        val totalMinutes = (ms / 60000L).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            minutes > 0 -> "${minutes}m"
            else -> "0m"
        }
    }

    fun formatClock(timeMs: Long): String {
        if (timeMs <= 0L) return "—"
        return SimpleDateFormat("h:mm a", Locale.getDefault())
            .format(timeMs)
            .lowercase(Locale.getDefault())
            .replace("a. m.", "a. m.")
            .replace("p. m.", "p. m.")
    }

    private fun aggregateUsageApps(
        usageStats: List<UsageStats>,
        launchableByPackage: Map<String, InstalledApp>
    ): List<DeviceUsageApp> {
        return usageStats
            .filter { it.packageName in launchableByPackage.keys && it.totalTimeInForeground > 0L }
            .groupBy { it.packageName }
            .mapNotNull { (packageName, stats) ->
                val app = launchableByPackage[packageName] ?: return@mapNotNull null
                DeviceUsageApp(
                    app = app,
                    totalTimeMs = stats.sumOf { it.totalTimeInForeground },
                    lastTimeUsed = stats.maxOf { it.lastTimeUsed },
                    openCount = 0
                )
            }
    }

    private fun queryEvents(
        manager: UsageStatsManager,
        startTime: Long,
        endTime: Long,
        launchableByPackage: Map<String, InstalledApp>
    ): EventAggregation {
        val events = manager.queryEvents(startTime, endTime)
        val event = UsageEvents.Event()
        val foregroundPackages = mutableSetOf<String>()
        val backgroundPackages = mutableSetOf<String>()
        val foregroundCounts = mutableMapOf<String, Int>()
        val unlockTimes = mutableListOf<Long>()
        val recent = mutableListOf<RecentUsageEventItem>()
        val foregroundStartByPackage = mutableMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val packageName = event.packageName ?: continue
            val app = launchableByPackage[packageName]

            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    if (app != null) {
                        foregroundPackages.add(packageName)
                        foregroundCounts[packageName] = (foregroundCounts[packageName] ?: 0) + 1
                        foregroundStartByPackage[packageName] = event.timeStamp
                        recent.add(RecentUsageEventItem(app, event.timeStamp, 0L))
                    }
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (app != null) {
                        backgroundPackages.add(packageName)
                        val start = foregroundStartByPackage.remove(packageName)
                        if (start != null) {
                            val duration = (event.timeStamp - start).coerceAtLeast(0L)
                            val index = recent.indexOfLast { it.app.packageName == packageName && it.durationMs == 0L }
                            if (index >= 0) recent[index] = recent[index].copy(durationMs = duration)
                        }
                    }
                }
                else -> if (isUnlockEvent(event.eventType)) unlockTimes.add(event.timeStamp)
            }
        }

        return EventAggregation(
            foregroundPackages = foregroundPackages,
            backgroundPackages = backgroundPackages,
            foregroundCounts = foregroundCounts,
            unlockCount = unlockTimes.size,
            recentEvents = recent.sortedByDescending { it.time }
        )
    }

    private fun isUnlockEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            eventType == UsageEvents.Event.KEYGUARD_HIDDEN || eventType == UsageEvents.Event.SCREEN_INTERACTIVE
        } else false
    }

    private fun List<UsageStats>.sumOfLaunchableTime(launchablePackages: Set<String>): Long {
        return filter { it.packageName in launchablePackages }.sumOf { it.totalTimeInForeground }
    }

    private fun getPeriodBounds(daysBack: Int): PeriodBounds {
        val end = Calendar.getInstance()
        val start = Calendar.getInstance()
        if (daysBack <= 1) {
            start.set(Calendar.HOUR_OF_DAY, 0)
        } else {
            start.add(Calendar.DAY_OF_YEAR, -daysBack + 1)
            start.set(Calendar.HOUR_OF_DAY, 0)
        }
        start.set(Calendar.MINUTE, 0)
        start.set(Calendar.SECOND, 0)
        start.set(Calendar.MILLISECOND, 0)
        return PeriodBounds(start.timeInMillis, end.timeInMillis)
    }

    private fun getPreviousPeriodBounds(daysBack: Int): Pair<Long, Long> {
        val current = getPeriodBounds(daysBack)
        val duration = current.second - current.first
        return (current.first - duration) to current.first
    }

    private fun formatHour(hour: Int): String {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
        }
        return SimpleDateFormat("h:mm a", Locale.getDefault())
            .format(calendar.time)
            .lowercase(Locale.getDefault())
            .replace("a. m.", "a. m.")
            .replace("p. m.", "p. m.")
    }

    private fun isSocialApp(app: InstalledApp): Boolean {
        val text = "${app.name} ${app.packageName}".lowercase(Locale.getDefault())
        return listOf("whatsapp", "facebook", "instagram", "messenger", "telegram", "tiktok", "twitter", "snapchat")
            .any { text.contains(it) }
    }

    private fun isProductivityApp(app: InstalledApp): Boolean {
        val text = "${app.name} ${app.packageName}".lowercase(Locale.getDefault())
        return listOf("drive", "docs", "sheets", "calendar", "gmail", "notion", "office", "word", "excel", "teams", "slack", "keep", "trello")
            .any { text.contains(it) }
    }

    private data class EventAggregation(
        val foregroundPackages: Set<String>,
        val backgroundPackages: Set<String>,
        val foregroundCounts: Map<String, Int>,
        val unlockCount: Int,
        val recentEvents: List<RecentUsageEventItem>
    )

    private data class PeriodBounds(val first: Long, val second: Long) {
        val activeHours: Int get() = ((second - first) / 3600000L).toInt().coerceAtLeast(1)
    }

    fun getRecentUsedApps(context: Context, allApps: List<InstalledApp>, limit: Int = 4, daysBack: Int = 7): List<InstalledApp> {
        return buildSummary(context, allApps, daysBack)?.recentEvents
            ?.map { it.app }
            ?.distinctBy { it.packageName }
            ?.take(limit)
            .orEmpty()
    }

    fun getMostUsedApps(context: Context, allApps: List<InstalledApp>, limit: Int = 4, daysBack: Int = 7): List<InstalledApp> {
        return buildSummary(context, allApps, daysBack)?.mostUsedApps
            ?.map { it.app }
            ?.take(limit)
            .orEmpty()
    }
}

