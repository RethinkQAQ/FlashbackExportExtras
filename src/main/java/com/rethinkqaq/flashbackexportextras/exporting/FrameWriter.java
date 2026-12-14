// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import java.io.IOException;

/** Open, write, finish and close are confined to one worker. */
public interface FrameWriter<T> extends AutoCloseable {
    void write(T frame) throws IOException;
    default void finish() throws IOException {}
    @Override void close();
}
