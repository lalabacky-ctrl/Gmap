package com.flyme.auto.keyserver.manager;

import com.flyme.auto.keyserver.handler.Calls;

public final class AVMManager {
    public static final AVMManager INSTANCE = new AVMManager();
    public static boolean shown;
    public static int sdk;

    public void controlAVM() {
        Calls.LOG.add("avm");
    }

    public boolean isInAvmFullScreen() {
        return shown;
    }

    public int getAvmStatusSDK() {
        return sdk;
    }
}
