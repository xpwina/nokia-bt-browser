package javax.bluetooth;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public class DiscoveryAgent {
    public static final int GIAC = 0x9E8B33;
    public static final int LIAC = 0x9E8B00;

    public boolean startInquiry(int accessCode, DiscoveryListener listener)
            throws BluetoothStateException {
        return true;
    }

    public int searchServices(int[] attrSet, UUID[] uuidSet, RemoteDevice btDev,
                              DiscoveryListener discListener)
            throws BluetoothStateException {
        return 0;
    }

    public boolean cancelInquiry(DiscoveryListener listener) { return true; }
    public boolean cancelServiceSearch(int transID) { return true; }
}