package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class ModeKeyHandler {
    public void onDisposeDefault(Context context, int state) {
        Calls.LOG.add("mode:" + state);
    }
}
