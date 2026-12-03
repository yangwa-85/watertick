package io.github.yangwa85.watertick

enum class AppDarkMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色"),
    ;

    companion object {
        fun fromId(id: String?): AppDarkMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class HomeStyle(val id: String, val label: String) {
    CUP("cup", "玻璃杯"),
    BOTTLE("bottle", "水瓶"),
    ORB("orb", "水球"),
    RING("ring", "圆环"),
    ;

    companion object {
        fun fromId(id: String?): HomeStyle =
            entries.firstOrNull { it.id == id } ?: CUP
    }
}

/** 首页容器里可以搭配的小配饰；cupOnly 的只在玻璃杯里有位置 */
enum class VesselAccessory(val id: String, val label: String, val cupOnly: Boolean = false) {
    STRAW("straw", "吸管", cupOnly = true),
    UMBRELLA("umbrella", "小纸伞", cupOnly = true),
    LEMON("lemon", "柠檬片"),
    ORANGE("orange", "橙片"),
    FLOWER("flower", "小花"),
    ICE("ice", "冰块"),
    MINT("mint", "薄荷叶"),
    BERRY("berry", "蓝莓"),
    BUBBLES("bubbles", "气泡"),
    DROPLETS("droplets", "水珠"),
    ;

    companion object {
        /** 默认搭配：只放一片柠檬和几颗气泡，保持干净 */
        val Default: Set<VesselAccessory> = setOf(LEMON, BUBBLES)

        /** ids 为 null 表示用户还没设置过，返回默认搭配 */
        fun fromIds(ids: Set<String>?): Set<VesselAccessory> {
            if (ids == null) return Default
            return entries.filter { it.id in ids }.toSet()
        }
    }
}
