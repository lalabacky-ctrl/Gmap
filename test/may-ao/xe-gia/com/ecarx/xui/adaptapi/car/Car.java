package com.ecarx.xui.adaptapi.car;

/** Mã phím của hãng và mã thuộc tính xe được coi là một, cho đơn giản. */
public class Car {
    public static IWrapper createWrapper(android.content.Context c) {
        return new IWrapper() {
            @Override public IPropertyId getWrappedPropertyId(int type, final int key) {
                return new IPropertyId() {
                    @Override public Integer getPropertyAdaptValue(int v) { return v; }
                    @Override public int getPropertyId() { return key; }
                    @Override public Integer getPropertyValue(int v) { return v; }
                };
            }
        };
    }
}
