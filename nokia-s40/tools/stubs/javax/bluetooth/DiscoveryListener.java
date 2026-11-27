package javax.bluetooth;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public interface DiscoveryListener {
    void deviceDiscovered(RemoteDevice btDevice, DeviceClass cod);
    void servicesDiscovered(int transID, ServiceRecord[] servRecord);
    void serviceSearchCompleted(int transID, int respCode);
    void inquiryCompleted(int discType);
}