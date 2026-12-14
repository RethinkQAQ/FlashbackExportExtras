// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

import java.util.HashMap;
import java.util.function.Consumer;

/** A bounded reorder window. Ownership transfers to the consumer when removed. */
public final class FrameCoordinator<T> {
    private final HashMap<Long, T> ready = new HashMap<>();
    private final Consumer<T> release;
    private final int capacity;
    private long captured, submitted;

    public FrameCoordinator(int capacity, Consumer<T> release) {
        this.capacity = capacity;
        this.release = release;
    }

    public void capture(long id) {
        if (id != captured || captured - submitted >= capacity)
            throw new IllegalStateException("Unexpected capture " + id + " at " + captured);
        captured++;
    }

    public void submit(long id, T frame) {
        if (id < submitted || id >= captured || ready.putIfAbsent(id, frame) != null) {
            release.accept(frame);
            throw new IllegalStateException("Stale, unknown or duplicate color frame " + id);
        }
    }

    public boolean ready() { return ready.containsKey(submitted); }
    public T take() {
        if (!ready()) throw new IllegalStateException("Missing color frame " + submitted);
        return ready.remove(submitted++);
    }
    public long captured() { return captured; }
    public long submitted() { return submitted; }
    public void verify(long written) {
        if (written != submitted || submitted != captured || !ready.isEmpty())
            throw new IllegalStateException("Incomplete export: captured=" + captured
                    + ", submitted=" + submitted + ", written=" + written);
    }
    public void discard() {
        ready.values().forEach(release);
        ready.clear();
    }
}
