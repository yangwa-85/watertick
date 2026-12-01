package io.github.yangwa85.watertick.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DrinkConfig(
    val id: String,
    val name: String,
    val iconKey: String,
    val defaultAmountMl: Int,
    val hidden: Boolean = false,
    val builtIn: Boolean = false,
)

@Serializable
data class RecordPreferences(
    val quickAmounts: List<Int> = DEFAULT_QUICK_AMOUNTS,
    val drinks: List<DrinkConfig> = defaultDrinks(),
    val lastDrinkName: String? = null,
    val lastAmountMl: Int? = null,
) {
    val visibleDrinks: List<DrinkConfig>
        get() = drinks.filterNot { it.hidden }.ifEmpty { defaultDrinks().take(1) }
}

val DEFAULT_QUICK_AMOUNTS = listOf(200, 250, 350)

/**
 * 常用量的统一约束。记录页、提醒弹窗、设置页都按这里来，
 * 避免出现「设置里能配 5 个、提醒弹窗只显示 4 个」这种对不上的情况。
 */
object QuickAmounts {
    /** 上限 8 个：2 列网格排 4 行，1080p 下提醒卡片仍然放得下 */
    const val MAX = 8
    const val MIN_ML = 50
    const val MAX_ML = 2000
    const val STEP_ML = 50
    val DEFAULTS = listOf(100, 200, 300)

    /** 新增时优先用的候选值 */
    val CANDIDATES = listOf(200, 250, 350, 150, 400, 500)

    fun nextFor(existing: List<Int>): Int {
        CANDIDATES.firstOrNull { it !in existing }?.let { return it }
        var next = MIN_ML
        while (next in existing && next < MAX_ML) next += STEP_ML
        return next.coerceIn(MIN_ML, MAX_ML)
    }
}

fun defaultDrinks(): List<DrinkConfig> = listOf(
    DrinkConfig("water", "白水", "water", 250, builtIn = true),
    DrinkConfig("coffee", "咖啡", "coffee", 200, builtIn = true),
    DrinkConfig("tea", "茶", "tea", 250, builtIn = true),
    DrinkConfig("milk", "牛奶", "milk", 250, builtIn = true),
    DrinkConfig("other", "其他", "other", 250, builtIn = true),
)

object RecordPreferencesCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun decode(raw: String?): RecordPreferences =
        raw?.let { runCatching { json.decodeFromString<RecordPreferences>(it) }.getOrNull() }
            ?.normalized()
            ?: RecordPreferences()

    fun encode(preferences: RecordPreferences): String =
        json.encodeToString(preferences.normalized())

    private fun RecordPreferences.normalized(): RecordPreferences {
        val quick = quickAmounts
            .filter { it in 50..2000 }
            .distinct()
            .take(5)
            .ifEmpty { DEFAULT_QUICK_AMOUNTS }
        val builtIns = defaultDrinks()
        val drinksById = drinks.associateBy { it.id }.toMutableMap()
        builtIns.forEach { builtIn ->
            if (drinksById[builtIn.id] == null) drinksById[builtIn.id] = builtIn
        }
        val normalizedDrinks = drinksById.values
            .map { drink ->
                drink.copy(
                    name = drink.name.trim().ifBlank { "饮水" },
                    defaultAmountMl = drink.defaultAmountMl.coerceIn(50, 2000),
                )
            }
            .distinctBy { it.id }
        val visible = normalizedDrinks.filterNot { it.hidden }
        val ensuredVisibility = if (visible.isEmpty()) {
            normalizedDrinks.map { drink ->
                if (drink.id == normalizedDrinks.first().id) drink.copy(hidden = false) else drink
            }
        } else {
            normalizedDrinks
        }
        return copy(
            quickAmounts = quick,
            drinks = ensuredVisibility,
            lastAmountMl = lastAmountMl?.coerceIn(50, 2000),
        )
    }
}
