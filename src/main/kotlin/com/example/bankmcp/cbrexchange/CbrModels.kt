package com.example.bankmcp.cbrexchange

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CbrResponse(
    val Date: String,
    val PreviousDate: String,
    val Timestamp: String,
    val Valute: Map<String, Valute>
)

@Serializable
data class Valute(
    val ID: String,
    val NumCode: String,
    val CharCode: String,
    val Nominal: Int,
    val Name: String,
    val Value: Double,
    val Previous: Double
)
