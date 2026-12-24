// SPDX-License-Identifier: Apache-2.0
package me.sandai.scheduling;

import me.sandai.power.ThermalRequest;

/**
 * One worker serializes both policy sources. A saved lease is only a candidate: every change
 * (including restore after process death) requires a fresh read matching our last write.
 */
abstract class SconfigWriter {
    // A boot marker without a complete pair records a hand-off to another writer.
    record State(int boot, int previous, int applied) {
        boolean yielded() { return previous < 0 || applied < 0; }
    }

    private final int boot;
    private State lease;
    private boolean dirty;
    private boolean retry;
    private volatile String status = "idle";
    private String before;
    private String submission;
    private String readback;

    SconfigWriter(int boot, State saved) {
        this.boot = boot;
        if (boot >= 0 && saved != null && saved.boot == boot) lease = saved;
    }

    abstract String read();
    abstract boolean writable();
    abstract boolean write(byte[] value);
    abstract boolean save(State next);

    final String status() { return status; }
    final boolean needsRetry() { return retry; }

    static Integer parse(String value) {
        if (value == null) return null;
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Null ends the managed interval. A request for zero explicitly selects Normal. */
    final int apply(ThermalRequest request) {
        before = submission = readback = "none";
        if (lease != null && lease.yielded()) {
            if (request != null) return finish("yielded", false);
            remember(null);
        }
        if (lease == null && request == null) return finish("idle", false);

        before = read();
        if (before == null) return finish("unreadable", true);
        Integer current = parse(before);
        if (current == null || current < 0) {
            if (lease != null) return lost("lost-invalid");
            return finish("invalid-original", true);
        }
        if (lease != null && current != lease.applied) return lost("lost");

        ThermalRequest target = request != null ? request : new ThermalRequest(-1, lease.previous);
        if (current == target.profile) {
            // Seeing the desired ID on entry doesn't prove it belongs to us.
            if (request == null) remember(null);
            return finish(lease == null ? "unowned" : "holding", false);
        }
        if (!writable()) return finish("not-writable", true);
        if (!write(target.encode())) {
            submission = "failed:" + target.profile;
            return finish("write-failed", true);
        }

        submission = "submitted:" + target.profile;
        int previous = lease == null ? current : lease.previous;
        remember(new State(boot, previous, target.profile));
        readback = read();
        if (readback == null) return finish("readback-unavailable", true);
        Integer observed = parse(readback);
        if (observed == null || observed != target.profile) return lost("lost-after-write");
        if (request == null) remember(null);
        return finish(request == null ? "restored" : "confirmed", false);
    }

    private int lost(String reason) {
        remember(new State(boot, -1, -1));
        return finish(reason, false);
    }

    private void remember(State next) {
        lease = next;
        dirty = true;
    }

    private int finish(String result, boolean shouldRetry) {
        if (dirty) dirty = !save(lease);
        retry = shouldRetry || dirty;
        String owner = lease == null ? "none" : lease.yielded() ? "yielded"
                : "previous:" + lease.previous + ",expected:" + lease.applied;
        status = "result=" + result + " before=" + before + " write=" + submission
                + " readback=" + readback + " lease=" + owner + " retry=" + retry
                + (dirty ? " save=failed" : "");
        return !retry && lease != null && !lease.yielded() ? lease.applied : -1;
    }
}
