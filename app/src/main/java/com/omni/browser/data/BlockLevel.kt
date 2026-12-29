package com.omni.browser.data

/**
 * 30.3: how hard the built-in blocker works on one site. Every site starts at [LIGHT]; the level
 * is changed per site with the shield button in the address bar.
 */
enum class BlockLevel(val label: String, val blurb: String) {
    OFF("Off", "Built-in blocking is off here. Ads and trackers load as normal."),
    LIGHT("Light", "Blocks most known trackers and some ads. The most balanced choice; sites rarely break."),
    STRONG("Strong", "Blocks more trackers and ads, and hides ad boxes on the page. Some sites may misbehave."),
    AGGRESSIVE("Aggressive", "Blocks almost all trackers and ads. Forms or pages may look wrong.");

    /** True when this level blocks at least as much as [other]. */
    fun atLeast(other: BlockLevel): Boolean = ordinal >= other.ordinal

    companion object {
        val DEFAULT = LIGHT

        fun parse(name: String?): BlockLevel = values().firstOrNull { it.name == name } ?: DEFAULT
    }
}
