package ru.alekseev.myapplication.utils

import kotlin.math.pow
import kotlin.math.round

fun formatUsd(value: Double): String {
    return "$" + (round(value * 1_000_000) / 1_000_000).toString()
}

fun Double.format(decimals: Int): String {
    val factor = 10.0.pow(decimals)
    return (round(this * factor) / factor).toString()
}