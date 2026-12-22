package com.cuberchat.messenger.domain.model

/** A shared location. Stored as "latitude,longitude" in the message text. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Not a place on Earth" }
    }

    fun encode(): String = "$latitude,$longitude"

    companion object {
        fun parse(text: String): GeoPoint? = runCatching {
            val (latitude, longitude) = text.split(',').map(String::toDouble)
            GeoPoint(latitude, longitude)
        }.getOrNull()
    }
}
