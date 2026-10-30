package com.androidkotlin.timestampkt.domain.model

enum class PhotoType(val label: String) {
    ARRIVAL("출근"),
    DEPARTURE("퇴근");

    fun reference(record: TimeRecord): String? = when (this) {
        ARRIVAL -> record.photoUri
        DEPARTURE -> record.departurePhotoUri
    }
}
