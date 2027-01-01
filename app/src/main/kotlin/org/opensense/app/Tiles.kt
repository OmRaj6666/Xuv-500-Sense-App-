package org.opensense.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.opensense.app.garage.TripService

/** Quick-settings tiles only open the right screen: starting anything important needs the phone unlocked and a look at it. */
abstract class OpenTile(private val route: String) : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated") override fun onClick() = unlockAndRun {
        val open: PendingIntent = Notices.open(this, route)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(open)
        else @Suppress("DEPRECATION") startActivityAndCollapse(android.content.Intent(this, MainActivity::class.java).putExtra("route", route).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
class SosTile : OpenTile("sos") { override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } } }
class TripTile : OpenTile("record") {
    override fun onStartListening() { val on = TripService.state.value.active; qsTile?.apply { state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; if (Build.VERSION.SDK_INT >= 29) subtitle = if (on) "Recording" else "Off"; updateTile() } }
}
