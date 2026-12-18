package ai.zenova.assistant.voice

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: tap to start Zenova hands-free mode / talk instantly. */
class ZenovaTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = if (ZenovaService.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "Zenova"
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (!ZenovaService.isRunning) {
            ZenovaService.start(this)
        } else {
            ZenovaService.listenNow(this)
        }
        qsTile?.let { it.state = Tile.STATE_ACTIVE; it.updateTile() }
    }
}
