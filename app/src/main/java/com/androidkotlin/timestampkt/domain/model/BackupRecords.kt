package com.androidkotlin.timestampkt.domain.model

data class BackupRecords(
    val records: List<TimeRecord>,
    val leaveRecords: List<LeaveRecord>,
    val leaveYearSettings: List<LeaveYearSetting>,
    val createdAt: Long? = System.currentTimeMillis()
)
