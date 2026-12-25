package com.flyme.auto.keyserver.handler;

import java.util.ArrayList;
import java.util.List;

/** Sổ ghi những gì AutoKeyServer giả được gọi làm. */
public final class Calls {
    public static final List<String> LOG = new ArrayList<>();
    /** Đang không lùi xe, mở app được. */
    public static boolean canStart = true;

    private Calls() {
    }
}
