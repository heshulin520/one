package dev.cockpit.launcher

object LauncherLayout {
    val cards = listOf("quick", "vehicle", "music", "favorites")
    fun normalizeOrder(order: List<String>): List<String> =
        order.filter { it in cards }.distinct().let { it + cards.filterNot(it::contains) }

    fun move(order: List<String>, id: String, destination: String): List<String> {
        val normalized = normalizeOrder(order).toMutableList()
        if (id !in cards || destination !in cards || id == destination) return normalized
        val index = normalized.indexOf(destination)
        normalized.remove(id)
        normalized.add(index.coerceAtMost(normalized.size), id)
        return normalized
    }

    fun bottomObstruction(rootTop: Int, rootHeight: Int, visibleBottom: Int): Int {
        require(rootHeight >= 0)
        return (rootTop.toLong() + rootHeight - visibleBottom)
            .coerceIn(0L, rootHeight.toLong()).toInt()
    }

    fun label(id: String) = when (id) {
        "quick" -> "快捷功能"
        "vehicle" -> "车辆状态"
        "music" -> "正在播放"
        else -> "常用应用"
    }
}
