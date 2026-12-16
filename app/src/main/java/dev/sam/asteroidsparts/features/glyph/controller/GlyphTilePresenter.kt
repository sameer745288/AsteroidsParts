package dev.sam.asteroidsparts.features.glyph.controller

import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile

/** Main-thread, listening-scoped static presentation. SystemUI owns visual transitions. */
internal class GlyphTilePresenter(
    private val context: Context,
    private val tile: () -> Tile?,
    private val staticIcon: (Boolean?) -> Int,
) {
    private data class Presentation(val enabled: Boolean?, val subtitle: String, val icon: Int)
    private var last: Presentation? = null

    fun show(enabled: Boolean?, subtitle: String) {
        val next = Presentation(enabled, subtitle, staticIcon(enabled))
        if (next == last) return
        val target = tile() ?: return
        if (next.icon != last?.icon) target.icon = Icon.createWithResource(context, next.icon)
        target.state = when (next.enabled) {
            true -> Tile.STATE_ACTIVE
            false -> Tile.STATE_INACTIVE
            null -> Tile.STATE_UNAVAILABLE
        }
        target.subtitle = next.subtitle
        target.updateTile()
        last = next
    }

    fun reset() { last = null }
}
