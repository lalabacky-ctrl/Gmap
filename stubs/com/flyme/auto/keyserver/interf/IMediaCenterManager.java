package com.flyme.auto.keyserver.interf;

/** Khai báo giả, chỉ để biên dịch. Lớp thật nằm sẵn trong AutoKeyServer: đường gửi lệnh tới trung tâm nhạc của xe. */
public interface IMediaCenterManager {
    void playNext();

    void playPrevious();

    void playFastForward();

    void playFastRewind();

    Integer getPlayState();
}
