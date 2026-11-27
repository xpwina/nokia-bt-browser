package javax.microedition.io;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** 编译期桩: 真实实现由手机端 CLDC 提供 */
public interface StreamConnection extends Connection {
    InputStream openInputStream() throws IOException;

    OutputStream openOutputStream() throws IOException;
}