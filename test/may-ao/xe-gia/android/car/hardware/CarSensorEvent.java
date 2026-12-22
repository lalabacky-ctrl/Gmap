package android.car.hardware;

public class CarSensorEvent {
    public static class CarSpeedData { public float carSpeed; }
    public CarSpeedData getCarSpeedData(CarSpeedData d) { return new CarSpeedData(); }
}
