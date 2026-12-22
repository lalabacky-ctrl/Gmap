package android.car.media;

public class CarAudioManager {
    public abstract static class CarVolumeCallback {
        public void onGroupVolumeChanged(int zone, int group, int flags) {}
        public void onMasterMuteChanged(int zone, int flags) {}
    }
    public int getGroupMaxVolume(int g) { return 30; }
    public int getGroupMinVolume(int g) { return 0; }
    public int getGroupVolume(int g) { return 10; }
    public int getVolumeGroupIdForUsage(int u) { return 0; }
    public boolean isGroupMute(int g) { return false; }
    public void registerCarVolumeCallback(CarVolumeCallback cb) {}
    public void setGroupMute(int g, boolean m, int f) {}
    public void setGroupVolume(int g, int v, int f) {}
}
