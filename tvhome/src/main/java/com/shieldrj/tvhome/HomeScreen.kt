package com.shieldrj.tvhome

// Works out what Google's home screen is showing from the list of things on it. No Android in this file.
// Google scrambles its ids, so this goes by words, shapes and places. All places are on a 1920 x 1080 screen.

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun holds(o: Box) = o.left >= left && o.right <= right && o.top >= top && o.bottom <= bottom
}

/** One thing on the screen. [parent] is its place in the list, or -1. */
data class Node(val kind: String, val id: String, val text: String, val box: Box, val focused: Boolean, val selected: Boolean, val parent: Int)

/** What must stay visible through the panel: [boxes] are Google's own buttons and pictures, [labels] the words drawn again. */
data class Holes(val boxes: List<Box> = emptyList(), val labels: List<Pair<String, Box>> = emptyList())

data class Look(
    /** Where the panel should end, or null when the ad banner is not on the screen in its usual place. */
    val panelBottom: Int? = null,
    /** The highlight is on the row of tabs at the top. */
    val onMenu: Boolean = false,
    /** The highlight is on the banner, which then fills the screen. */
    val onAd: Boolean = false,
    /** The highlight is on the first row of suggestions. */
    val onFirstRow: Boolean = false,
    /** The first row of suggestions, as a place in the list. */
    val firstRow: Int? = null,
    /** The sponsored cards between the rows. */
    val cards: List<Box> = emptyList(),
    /** The highlight is on one of those cards. */
    val onCard: Boolean = false,
    val holes: Holes = Holes()
)

object HomeScreen {
    const val PANEL_TOP = 153
    private const val AD = "Sponsored"

    fun read(nodes: List<Node>): Look {
        val menu = nodes.any { it.id.endsWith("top_nav_tab") }
        val home = menu && nodes.any { it.kind == "TextView" && it.text == "Home" && it.selected }
        val focus = nodes.firstOrNull { it.focused }
        val row = nodes.indexOfFirst { it.kind == "GridView" && it.text.isNotEmpty() }.takeIf { it >= 0 }
        val heading = row?.let { r -> nodes.firstOrNull { it.kind == "TextView" && it.text == nodes[r].text && it.box.top in 520..760 } }
        val cards = nodes.indices.filter { nodes[it].kind == "TextView" && nodes[it].text == AD && !inBanner(nodes, it) }.mapNotNull { card(nodes, it) }.distinct()
        val top = home && heading != null
        return Look(
            panelBottom = if (top) heading!!.box.top - 4 else null,
            onMenu = top && focus != null && focus.box.bottom <= PANEL_TOP,
            onAd = home && heading == null && row != null && nodes[row].box.top > 860 && focus != null && focus.box.bottom > PANEL_TOP,
            onFirstRow = !menu && heading != null && focus != null && nodes[row!!].box.holds(focus.box),
            firstRow = row,
            cards = cards,
            onCard = focus != null && cards.any { it.holds(focus.box) },
            holes = if (top) holes(nodes, heading!!.box.top) else Holes()
        )
    }

    private fun holes(nodes: List<Node>, below: Int): Holes {
        val head = nodes.filter { it.box.bottom <= PANEL_TOP && it.box.top > 40 && it.box.height > 0 }
        fun around(some: List<Node>, side: Int): Box? = if (some.isEmpty()) null else
            Box(some.minOf { it.box.left } - side, some.minOf { it.box.top } - side, some.maxOf { it.box.right } + side, some.maxOf { it.box.bottom } + side)
        val tabs = around(head.filter { it.id.endsWith("top_nav_tab") }, 8)
        val face = around(head.filter { it.kind == "ImageView" && tabs != null && it.box.right < tabs.left }, 6)
        val buttons = around(head.filter { it.kind == "Button" && tabs != null && it.box.left > tabs.right }, 12)
        val grids = nodes.indices.filter { nodes[it].kind == "GridView" && nodes[it].box.top >= below }
        val items = nodes.filter { it.parent in grids && it.box.width > 0 && it.box.height > 0 }.map {
            // The apps are circles with room for a name below, which shows only when one is highlighted.
            if (it.box.width < 200 && it.box.left > 0 && it.box.right < 1900) it.box.copy(bottom = minOf(it.box.bottom, it.box.top + it.box.width)) else it.box
        }
        val names = grids.map { nodes[it].text }
        val labels = nodes.filter { it.kind == "TextView" && it.text in names && it.box.top >= below }.map { it.text to it.box }
        return Holes(listOfNotNull(face, tabs, buttons) + items, labels)
    }

    /** The nearest row below the highlight, or above it, as a place in the list. */
    fun beyond(nodes: List<Node>, down: Boolean): Int? {
        val from = nodes.firstOrNull { it.focused }?.box ?: return null
        val rows = nodes.indices.filter { nodes[it].kind == "GridView" && nodes[it].text.isNotEmpty() }
        return if (down) rows.filter { nodes[it].box.top >= from.bottom }.minByOrNull { nodes[it].box.top }
        else rows.filter { nodes[it].box.bottom <= from.top }.maxByOrNull { nodes[it].box.bottom }
    }

    /** The banner reads itself out as one sentence that starts "Sponsored." */
    private fun inBanner(nodes: List<Node>, at: Int) = generateSequence(nodes[at].parent) { nodes[it].parent }
        .takeWhile { it >= 0 }.any { nodes[it].text.startsWith("$AD.") }

    /** The largest thing around the word that is still a card and not the whole page. */
    private fun card(nodes: List<Node>, at: Int): Box? = generateSequence(nodes[at].parent) { nodes[it].parent }
        .takeWhile { it >= 0 }.map { nodes[it].box }.lastOrNull { it.width in 1000..1800 && it.height in 1..620 }
}
