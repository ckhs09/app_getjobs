package com.getjobs.mobile;

/** A stale callback never belongs to the current form or a different channel. */
final class AiRequestGate {
    private long generation;
    synchronized long begin() { return ++generation; }
    synchronized void invalidate() { generation++; }
    synchronized boolean current(long token) { return token == generation; }
}