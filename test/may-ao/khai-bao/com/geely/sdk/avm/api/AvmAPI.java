package com.geely.sdk.avm.api;

/** Chỉ để biên dịch: lớp thật nằm trong AutoKeyServer. Đây là các hàm nó gọi khi bật / tắt camera 360. */
public abstract class AvmAPI {
    public abstract int getAvmCurrentStatus();
    public abstract int openAvm();
    public abstract int closeAvm();
}
