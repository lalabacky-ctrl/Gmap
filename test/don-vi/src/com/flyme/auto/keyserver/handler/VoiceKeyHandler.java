package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class VoiceKeyHandler {
    public void onDisposeDefault(Context context, int state) {
        Calls.LOG.add("voice:" + state);
    }

    public void handleLongPress(Context context, boolean provisioned) {
        Calls.LOG.add("voice:giu");
    }
}
