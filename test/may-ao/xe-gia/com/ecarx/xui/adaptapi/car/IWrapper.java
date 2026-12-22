package com.ecarx.xui.adaptapi.car;

public interface IWrapper {
    interface IPropertyId {
        Integer getPropertyAdaptValue(int value);
        int getPropertyId();
        Integer getPropertyValue(int value);
    }
    IPropertyId getWrappedPropertyId(int type, int key);
}
