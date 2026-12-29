package auk.dialer.vroot.testing

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.graphics.Color
import android.os.Handler
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWallpaperManager

/** A wallpaper and the colours Android draws from it, the main one first. For `@Config(shadows = [FakeWallpaper::class])`. */
@Implements(WallpaperManager::class)
class FakeWallpaper : ShadowWallpaperManager() {
    @Implementation
    fun getWallpaperColors(which: Int): WallpaperColors? =
        if (which == WallpaperManager.FLAG_SYSTEM && colors.isNotEmpty()) colors.map(Color::valueOf).let { WallpaperColors(it[0], it.getOrNull(1), it.getOrNull(2)) } else null

    @Implementation
    fun addOnColorsChangedListener(listener: WallpaperManager.OnColorsChangedListener, handler: Handler) {
        listeners += listener
    }

    @Implementation
    fun removeOnColorsChangedListener(listener: WallpaperManager.OnColorsChangedListener) {
        listeners -= listener
    }

    companion object {
        private var colors: List<Int> = emptyList()
        private val listeners = mutableListOf<WallpaperManager.OnColorsChangedListener>()
        val watchers: Int get() = listeners.size

        fun show(vararg colors: Int, which: Int = WallpaperManager.FLAG_SYSTEM) {
            this.colors = colors.toList()
            listeners.toList().forEach { it.onColorsChanged(null, which) }
        }

        fun forget() {
            colors = emptyList()
            listeners.clear()
        }
    }
}
