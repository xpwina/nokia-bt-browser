package javax.bluetooth;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public class DeviceClass {
    public DeviceClass(int record) {}

    public int getMajorDeviceClass() { return 0; }

    public int getMinorDeviceClass() { return 0; }
}