package com.example.core

import com.example.model.Shop
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object ShopScheduleUtils {

    private val dayMap = mapOf(
        Calendar.SUNDAY to "Sun",
        Calendar.MONDAY to "Mon",
        Calendar.TUESDAY to "Tue",
        Calendar.WEDNESDAY to "Wed",
        Calendar.THURSDAY to "Thu",
        Calendar.FRIDAY to "Fri",
        Calendar.SATURDAY to "Sat",
    )

    fun isShopOpenNow(shop: Shop, now: Calendar = Calendar.getInstance()): Boolean {
        if (shop.shopStatus != "ACTIVE" || shop.verificationStatus != "VERIFIED") return false
        if (shop.manuallyClosed) return false

        val todayShort = dayMap[now.get(Calendar.DAY_OF_WEEK)] ?: ""
        if (shop.weeklyHoliday.isNotBlank() &&
            shop.weeklyHoliday.startsWith(todayShort, ignoreCase = true)
        ) {
            return false
        }
        if (shop.workingDays.isNotEmpty() &&
            shop.workingDays.none { it.equals(todayShort, ignoreCase = true) }
        ) {
            return false
        }

        val openMinutes = parseTimeToMinutes(shop.openingTime) ?: return true
        val closeMinutes = parseTimeToMinutes(shop.closingTime) ?: return true
        val currentMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        return if (closeMinutes >= openMinutes) {
            currentMinutes in openMinutes until closeMinutes
        } else {
            currentMinutes >= openMinutes || currentMinutes < closeMinutes
        }
    }

    private fun parseTimeToMinutes(raw: String): Int? {
        val cleaned = raw.trim().uppercase(Locale.US)
        val formats = listOf("hh:mm a", "h:mm a", "HH:mm", "H:mm")
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.isLenient = false
                val date = sdf.parse(cleaned) ?: continue
                val cal = Calendar.getInstance().apply { time = date }
                return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            } catch (_: Exception) {
                // Try next format
            }
        }
        return null
    }
}
