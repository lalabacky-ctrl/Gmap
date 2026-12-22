package com.ecarx.xui.adaptapi.policy;

public class Policy {
    public static Policy create(android.content.Context c) { return new Policy(); }
    public IAudioAttributes getAudioAttributes() {
        return new IAudioAttributes() {
            @Override public int getCurrentActiveUsage(int zone) { return 1; }
        };
    }
}
