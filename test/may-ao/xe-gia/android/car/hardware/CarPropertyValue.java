package android.car.hardware;

public class CarPropertyValue<T> {
    private final int property;
    private final T value;
    public CarPropertyValue(int property, T value) { this.property = property; this.value = value; }
    public int getAreaId() { return 0; }
    public int getPropertyId() { return property; }
    public int getStatus() { return 0; }
    public T getValue() { return value; }
}
