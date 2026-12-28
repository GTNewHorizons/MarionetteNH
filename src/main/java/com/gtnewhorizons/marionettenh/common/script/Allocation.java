package com.gtnewhorizons.marionettenh.common.script;

import java.lang.management.ManagementFactory;

/** Allocation counting on its own, for a JVM without the extension that does it. */
final class Allocation {

    private static final Counter COUNTER = counter();

    private interface Counter {

        long bytes();
    }

    private Allocation() {}

    /** Bytes this thread has allocated so far, or -1 when the JVM doesn't count them. */
    static long bytes() {
        return COUNTER.bytes();
    }

    private static Counter counter() {
        try {
            com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory
                .getThreadMXBean();
            return () -> threads.getThreadAllocatedBytes(
                Thread.currentThread()
                    .getId());
        } catch (LinkageError | ClassCastException e) {
            return () -> -1;
        }
    }
}
