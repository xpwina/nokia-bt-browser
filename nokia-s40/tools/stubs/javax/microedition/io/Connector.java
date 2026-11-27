package javax.microedition.io;

import java.io.IOException;

/** 编译期桩: 真实实现由手机端 CLDC 提供 */
public class Connector {
    public static final int READ = 1;
    public static final int WRITE = 2;
    public static final int READ_WRITE = 3;

    public static Connection open(String name, int mode) throws IOException { return null; }
}