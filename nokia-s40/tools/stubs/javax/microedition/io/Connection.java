package javax.microedition.io;

import java.io.IOException;

/** 编译期桩: 真实实现由手机端 CLDC 提供 */
public interface Connection {
    void close() throws IOException;
}