package com.francisco.nexoappslabs.data.entity

data class AppUsageSnapshotEntity(
    val packageName: String,
    val appName: String,
    val lastUsedAt: Long,
    val source: String,
    val updatedAt: Long
)
