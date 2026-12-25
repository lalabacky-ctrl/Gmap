package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class HomeKeyHandler {
    public void onDisposeDefault(Context context, int state) {
        Calls.LOG.add("home:" + state);
    }
}
