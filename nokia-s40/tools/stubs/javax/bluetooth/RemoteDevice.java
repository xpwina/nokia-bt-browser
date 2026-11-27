package javax.bluetooth;

import java.io.IOException;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public class RemoteDevice {
    protected RemoteDevice(String address) {}

    public String getBluetoothAddress() { return null; }

    public String getFriendlyName(boolean alwaysAsk) throws IOException { return null; }

    public boolean equals(Object obj) { return false; }

    public int hashCode() { return 0; }
}