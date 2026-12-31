package com.shieldrj.tvhome

// Turns Google's home screen into what plays at the drive-in. No Android in this file.

/** One thing in a row: [art] is where its picture is, without the words Google puts under it. */
data class Card(val words: String, val art: Box, val focused: Boolean)

data class Shelf(val name: String, val cards: List<Card>, val apps: Boolean) {
    val at get() = cards.indexOfFirst { it.focused }
}

/** A word on Google's top menu. */
data class Tab(val name: String, val focused: Boolean)

data class Bill(
    /** The row on the screens: the highlighted one, or the first one while the menu or the apps are highlighted. */
    val shelf: Shelf? = null,
    val apps: Shelf? = null,
    /** Empty unless the highlight is on the menu. */
    val menu: List<Tab> = emptyList(),
    /** What Google says beside its large picture, which only the first row has. */
    val title: String = "",
    val details: String = "",
    /** Google greys its rows while the menu is highlighted. */
    val dim: Boolean = false,
    /** Google's words that run over the clear part of its large picture. */
    val over: List<Box> = emptyList()
) {
    val now get() = shelf?.let { it.cards.getOrNull(it.at.coerceAtLeast(0)) }
    val next get() = shelf?.let { it.cards.drop(it.at.coerceAtLeast(0) + 1).take(3) }.orEmpty()
    val onApps get() = apps != null && apps.at >= 0
    /** Which card is highlighted, wherever it is on the page just now. */
    val at get() = Triple(shelf?.name, shelf?.at, now?.words)
    /** Google shows a large picture for the highlighted card. */
    val large get() = title.isNotEmpty()
}

object DriveIn {
    /** Where the clear part of Google's large picture is. Its left side fades out behind the words. */
    val LARGE = Box(1010, 62, 1880, 551)
    /** Where the whole picture is. The card below shows the same one, so it can fill in behind Google's words. */
    val WHOLE = Box(576, 0, 1920, 756)

    /** The tab that is open, or null when the page does not say. For a moment, while the highlight leaves the menu, it does not. */
    fun tab(nodes: List<Node>): String? {
        val tabs = nodes.filter { it.id.endsWith("top_nav_tab") }
        return nodes.firstOrNull { n -> n.kind == "TextView" && n.selected && n.text.isNotBlank() && tabs.any { it.box.holds(n.box) } }?.text
    }

    /** Google's buttons are named for people who cannot see them, in whole sentences. */
    private fun short(name: String) = when {
        name.startsWith("Logged in") -> "Account"
        "notification" in name -> "Settings"
        else -> name.substringBefore(",").substringBefore(". ")
    }

    /** Null when this is not a page of rows. */
    fun read(nodes: List<Node>): Bill? {
        val shelves = nodes.indices.filter { nodes[it].kind == "GridView" && nodes[it].text.isNotEmpty() }.mapNotNull { shelf(nodes, it) }
        if (shelves.isEmpty()) return null
        val head = nodes.filter { it.box.bottom <= HomeScreen.PANEL_TOP && it.box.top > 40 && it.box.height > 0 }
        val onMenu = nodes.any { it.id.endsWith("top_nav_tab") } && head.any { it.focused }
        val films = shelves.filter { !it.apps }
        val shelf = films.firstOrNull { it.at >= 0 } ?: films.firstOrNull()
        val grid = nodes.firstOrNull { it.kind == "GridView" && it.text == shelf?.name }
        val large = shelf != null && shelf.at >= 0 && grid != null && grid.box.top in 640..760
        val words = if (large) nodes.filter { it.box.left >= 116 && it.box.top in 100..539 && it.box.bottom <= 640 && it.text.isNotBlank() && it.kind != "GridView" } else emptyList()
        val title = words.firstOrNull { it.box.left == 116 }
        return Bill(
            shelf, shelves.firstOrNull { it.apps }, if (onMenu) menu(nodes, head) else emptyList(),
            title?.text.orEmpty(), title?.let { details(words.filter { w -> w.box.top >= it.box.bottom && w.text != it.text }) }.orEmpty(), onMenu,
            words.filter { it.kind == "TextView" && it.box.right > LARGE.left && it.box.left < LARGE.right }.map { it.box }
        )
    }

    private fun shelf(nodes: List<Node>, at: Int): Shelf? {
        val all = nodes.filter { it.parent == at && it.box.width > 0 }
        val whole = all.filter { it.box.left >= 0 && it.box.right <= 1910 && it.box.width > 100 }
        if (whole.isEmpty()) return null
        val apps = whole.all { it.box.width in 100..200 }
        return Shelf(nodes[at].text, whole.map {
            val high = if (apps) it.box.width else it.box.width * 9 / 16
            Card(it.text, it.box.copy(bottom = it.box.top + high), it.focused)
        }, apps)
    }

    private fun menu(nodes: List<Node>, head: List<Node>): List<Tab> {
        val tabs = head.filter { it.id.endsWith("top_nav_tab") }.mapNotNull { t ->
            val name = t.text.ifBlank { head.firstOrNull { it.kind == "TextView" && t.box.holds(it.box) }?.text.orEmpty() }
            if (name.isBlank()) null else t.box.left to Tab(name, t.focused || head.any { it.focused && t.box.holds(it.box) })
        }
        val first = tabs.minOfOrNull { it.first } ?: return emptyList()
        val rest = head.filter { (it.kind == "Button" || it.kind == "ImageView" && it.box.right < first) && it.text.isNotBlank() }
            .map { b -> b.box.left to Tab(short(b.text), b.focused || generateSequence(b.parent) { nodes[it].parent }.takeWhile { it >= 0 }.any { nodes[it].focused && nodes[it].box.width < 200 }) }
        return (tabs + rest).sortedBy { it.first }.map { it.second }.distinctBy { it.name }
    }

    /** "HBO Max, 85% on Rotten Tomatoes, Action, 2022" out of the small print beside the large picture. */
    private fun details(words: List<Node>): String {
        val said = mutableListOf<String>()
        for (w in words) {
            val t = w.text.trim()
            when {
                w.box.height > 60 || t.length > 60 -> Unit
                "Rotten Tomatoes" in t -> said += t.substringAfter(": ")
                "IMDb" in t || t.startsWith("Content rating") || t.matches(Regex("""\d+%|\d+(\.\d+)?|TV-\S+|TV \S+|PG(-13)?|G|R|NR""")) && !t.matches(Regex("""(19|20)\d\d""")) -> Unit
                else -> said += t
            }
        }
        return said.distinct().take(4).joinToString(", ")
    }

    private val TAIL = Regex("""(\d+ percent watched|resume now|.*rating: .*|duration.*|free.*|watch now.*|with .* views)""", RegexOption.IGNORE_CASE)

    /** The lower rows say everything in one breath: "Bee Movie, The Roku Channel, rotten rating: 49% on Rotten Tomatoes". */
    fun split(said: String): Pair<String, String> {
        Regex("""^(.*), Released (.+?) on channel (.+?)(?: with ([\d.,]+[KMB]?) views.*)?$""").find(said)?.let { m ->
            val (title, age, channel, views) = m.destructured
            return title to listOf(channel, if (views.isEmpty()) "" else "$views views", age).filter { it.isNotEmpty() }.joinToString(", ")
        }
        val parts = said.split(", ").toMutableList()
        val tail = mutableListOf<String>()
        while (parts.size > 1 && TAIL.matches(parts.last().trim())) tail += parts.removeAt(parts.lastIndex)
        val app = if (parts.size > 1) parts.removeAt(parts.lastIndex).replace(" • ", ", ") else ""
        val extra = tail.reversed().mapNotNull { t -> if ("Rotten Tomatoes" in t) t.substringAfter(": ") else if ("percent watched" in t) t.replace(" percent", "%") else null }
        return parts.joinToString(", ") to (listOf(app) + extra).filter { it.isNotEmpty() }.joinToString(", ")
    }

    /** What goes under the big screen: a title and a line of small print. */
    fun caption(bill: Bill, firstRow: String): Pair<String, String> {
        val now = bill.now ?: return "" to ""
        val (title, more) = if (bill.large) bill.title to bill.details else split(now.words).let { if (it.first.startsWith("Column ")) "" to "" else it }
        val row = bill.shelf?.name.orEmpty()
        return title to if (row == firstRow || row.isEmpty()) more else listOf(row, more).filter { it.isNotEmpty() }.joinToString(": ")
    }

    /** Which six apps are on the lamps, so that the highlighted one always is. */
    fun lamps(count: Int, at: Int, first: Int): Int = when {
        at < 0 -> 0
        at < first -> at
        at >= first + 6 -> at - 5
        else -> first
    }.coerceIn(0, (count - 6).coerceAtLeast(0))
}
