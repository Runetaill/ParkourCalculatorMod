package de.legoshi.parkourcalc.core.route.hop;

final class LineStays {

    static final LineStays NONE = new LineStays(null);
    private static final int MOST = 8;

    private final HopTail tail;
    private final HopNode[][] joints = new HopNode[2][];

    LineStays(HopTail tail) {
        this.tail = tail;
    }

    HopTail then(HopTail next, int waits) {
        if (tail == null) {
            return null;
        }
        int slow = HopTree.isSlow(next.start) ? 1 : 0;
        HopNode[] all;
        synchronized (this) {
            all = joints[slow];
            if (all == null) {
                all = HopLines.stays(tail, next, MOST);
                joints[slow] = all;
            }
        }
        if (waits > MOST || all[0].scene != next.end().line()[0].scene) {
            return HopLines.then(tail, next, waits);
        }
        return tail.then(next, all[waits]);
    }
}
