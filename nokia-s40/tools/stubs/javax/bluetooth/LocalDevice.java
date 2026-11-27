package javax.bluetooth;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public class LocalDevice {
    public static LocalDevice getLocalDevice() throws BluetoothStateException {
        return new LocalDevice();
    }
    public DiscoveryAgent getDiscoveryAgent() { return new DiscoveryAgent(); }
    public String getBluetoothAddress() { return null; }
    public String getFriendlyName() { return null; }
}