
package com.serhio.wearload;

import java.io.ByteArrayOutputStream;

public class ByteArrayNoThrowOutputStream extends ByteArrayOutputStream {
    public ByteArrayNoThrowOutputStream(int size) {
        super(size);
    }

    @Override
    public void close() {
        // Do nothing
    }
}
