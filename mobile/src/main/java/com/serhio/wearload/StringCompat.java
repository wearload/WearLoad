
package com.serhio.wearload;

import java.nio.charset.Charset;

public class StringCompat {
    public static byte[] getBytes(String s, String charset) {
        return s.getBytes(Charset.forName(charset));
    }
}
