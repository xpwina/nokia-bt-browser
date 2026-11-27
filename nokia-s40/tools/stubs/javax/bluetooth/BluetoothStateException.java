package javax.bluetooth;

import java.io.IOException;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public class BluetoothStateException extends IOException {
    public BluetoothStateException() {}
    public BluetoothStateException(String msg) { super(msg); }
}