// SPDX-License-Identifier: LGPL-3.0-or-later
package com.rethinkqaq.flashbackexportextras.exporting;

/** One render-thread session, also visible to the output worker. */
public final class ExportSession {
    public enum State { PREPARING, RUNNING, DRAINING, COMPLETED, CANCELLED, FAILED }
    public final ExportRequest request;
    private volatile State state = State.PREPARING;

    public ExportSession(ExportRequest request) { this.request = request; }
    public State state() { return state; }
    public boolean cancelled() { return state == State.CANCELLED; }
    public void start() { transition(State.PREPARING, State.RUNNING); }
    public void drain() { transition(State.RUNNING, State.DRAINING); }
    public void complete() { transition(State.DRAINING, State.COMPLETED); }
    public void cancel() { if (state == State.RUNNING || state == State.DRAINING) state = State.CANCELLED; }
    public void fail() { if (!cancelled() && state != State.COMPLETED) state = State.FAILED; }

    private void transition(State from, State to) {
        if (cancelled()) return;
        if (state != from) throw new IllegalStateException("Invalid export transition " + state + " -> " + to);
        state = to;
    }
}
