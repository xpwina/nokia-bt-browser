package javax.bluetooth;

/** 编译期桩: 真实实现由手机端 JSR-82 提供 */
public interface ServiceRecord {
    public static final int NOAUTHENTICATE_NOENCRYPT = 0;
    public static final int AUTHENTICATE_NOENCRYPT = 1;
    public static final int AUTHENTICATE_ENCRYPT = 2;

    String getConnectionURL(int requiredSecurity, boolean mustBeMaster);
}