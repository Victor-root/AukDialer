package auk.dialer.vroot.controller.fakecall

import auk.dialer.vroot.controller.journal.Journal
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import android.widget.Toast
import androidx.annotation.RequiresApi
import auk.dialer.vroot.R
import java.util.Date
import org.koin.android.ext.android.inject

/** The fake call in the quick settings: a tap asks for it, another calls it off while it waits. */
class FakeCallTileService : TileService() {
    private val fakeCalls: FakeCalls by inject()

    override fun onStartListening() = showState()

    override fun onClick() {
        Journal.note { "quick settings: fake call tapped" }
        if (fakeCalls.scheduledAt != null) fakeCalls.cancel() else fakeCalls.start()
        showState()
    }

    private fun showState() {
        val tile = qsTile ?: return
        val at = fakeCalls.scheduledAt
        tile.state = if (at != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = at?.let { DateFormat.getTimeFormat(this).format(Date(it)) }
        tile.updateTile()
    }

    companion object {
        fun refresh(context: Context) =
            requestListeningState(context, ComponentName(context, FakeCallTileService::class.java))

        /** Has Android offer to add the tile, in its own dialog. */
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun offer(context: Context) {
            context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(context, FakeCallTileService::class.java),
                context.getString(R.string.fake_call_title),
                Icon.createWithResource(context, R.drawable.ic_fake_call),
                context.mainExecutor
            ) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    Toast.makeText(context, R.string.fake_call_tile_already, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
