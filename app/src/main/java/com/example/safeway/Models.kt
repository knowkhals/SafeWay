package com.example.safeway

import org.osmdroid.util.GeoPoint

data class Report(
    val id: String,
    val category: String,
    val title: String,
    val description: String,
    val lat: Double,
    val lon: Double,
    val timestamp: Long
)

data class SafeHaven(
    val name: String,
    val type: String,
    val lat: Double,
    val lon: Double
)

data class RawRoute(
    val points: List<GeoPoint>,
    val distanceM: Double,
    val durationS: Double,
    val tag: String = ""
)

data class ScoreResult(
    val score: Int,
    val nearby: Int,
    val safeHavensCount: Int,
    val counts: Map<String, Int>
)

data class RouteOption(
    val label: String,
    val points: List<GeoPoint>,
    val distanceKm: Double,
    val baseMinutes: Int,
    val safetyScore: Int,
    val summary: String,
    val isSafe: Boolean
)

data class TripRecord(
    val id: String,
    val destination: String,
    val mode: String,
    val distanceKm: Double,
    val durationMin: Int,
    val safetyScore: Int,
    val timestamp: Long
)

data class ChatMessage(
    val text: String,
    val isUser: Boolean,
    val time: String
)

data class EmergencyContact(
    val id: String,
    val name: String,
    val phone: String
)

data class WeatherInfo(
    val tempCelsius: Int,
    val condition: String,
    val precipitationMm: Double,
    val windKmh: Int,
    val humidityPercent: Int,
    val isRainy: Boolean,
    val advice: String
)
