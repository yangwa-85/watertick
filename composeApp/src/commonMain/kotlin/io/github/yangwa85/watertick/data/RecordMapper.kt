package io.github.yangwa85.watertick.data

import io.github.yangwa85.watertick.DrinkRecord
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

fun WaterEntryEntity.toDrinkRecord(
    today: LocalDate = Clock.System.now()
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date,
): DrinkRecord {
    val local = Instant.fromEpochMilliseconds(occurredAt)
        .toLocalDateTime(TimeZone.currentSystemDefault())
    val dayOffset = today.toEpochDays() - local.date.toEpochDays()
    val clock = "${
        local.hour.toString().padStart(2, '0')
    }:${local.minute.toString().padStart(2, '0')}"
    val timeLabel = when (dayOffset) {
        0 -> clock
        1 -> "昨天 $clock"
        2 -> "前天 $clock"
        else -> "${local.monthNumber}月${local.dayOfMonth}日 $clock"
    }

    return DrinkRecord(
        id = id,
        time = timeLabel,
        drink = drinkType,
        amountMl = amountMl,
        occurredAt = occurredAt,
        createdAt = createdAt,
        source = source,
        dayOffset = dayOffset,
    )
}
