package net.typeblog.socks;

import android.content.Intent;

/** Private entry point for a tile action that needs a visible confirmation. */
public final class TileActionActivity extends MainActivity {
    static final String EXTRA_ACTION = "quick_tile_action";
    static final int NONE = 0, CONNECT = 1, DISCONNECT = 2, TOGGLE = 3;

    @Override
    int readTileAction(Intent intent) {
        return intent.getIntExtra(EXTRA_ACTION, NONE);
    }
}
