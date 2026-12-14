// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class FfmpegWriterTest {
    private static class FakeProcess extends Process {
        final ByteArrayOutputStream pipe = new ByteArrayOutputStream();
        boolean running = true, stalled, killed;
        int code;
        public OutputStream getOutputStream() { return pipe; }
        public InputStream getInputStream() { return InputStream.nullInputStream(); }
        public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        public boolean waitFor(long timeout, TimeUnit units) { running = stalled; return !running; }
        public int waitFor() { return code; }
        public int exitValue() { if (running) throw new IllegalThreadStateException(); return code; }
        public void destroy() { running = false; killed = true; }
    }

    @Test void preservesRateAndOrder() throws Exception {
        var args = FfmpegWriter.command(Path.of("demo.mp4"), 16, 16, 23.976, 500000).command();
        assertEquals("23.976", args.get(args.indexOf("-framerate")+1));
        var process = new FakeProcess();
        try (var writer = new FfmpegWriter(process, 2, 5)) {
            writer.write(ByteBuffer.wrap(new byte[]{1,2}));
            writer.write(ByteBuffer.wrap(new byte[]{3,4}));
            assertThrows(IOException.class, () -> writer.write(ByteBuffer.allocate(3)));
            writer.finish();
        }
        assertArrayEquals(new byte[]{1,2,3,4}, process.pipe.toByteArray());
        assertFalse(process.killed);
    }

    @Test void catchesBadExitAndKillsStalledEncoder() {
        for (boolean stall : new boolean[]{true,false}) {
            var process = new FakeProcess();
            process.code = 9;
            process.stalled = stall;
            try (var writer = new FfmpegWriter(process, 2, 5)) {
                assertThrows(IOException.class, writer::finish);
                assertEquals(stall, process.killed);
            }
        }
    }

    @Test void propagatesBrokenPipe() {
        var process = new FakeProcess() {
            public OutputStream getOutputStream() {
                return new OutputStream() {
                    public void write(int b) throws IOException { throw new IOException("pipe"); }
                };
            }
        };
        try (var writer = new FfmpegWriter(process, 2, 5)) {
            assertThrows(IOException.class, () -> writer.write(ByteBuffer.allocate(2)));
        }
        assertTrue(process.killed);
    }
}
