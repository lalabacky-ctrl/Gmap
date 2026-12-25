package com.flyme.auto.keyserver.utils;

import com.flyme.auto.keyserver.handler.Calls;

public final class BinderUtil {
    public static final Companion Companion = new Companion();

    public static final class Companion {
        public boolean enableStartAPP() {
            return Calls.canStart;
        }
    }
}
