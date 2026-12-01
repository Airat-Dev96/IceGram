package org.icegram.messenger;

import java.util.List;

public final class DeletedTimelineViewport {
    private boolean pending;
    private boolean anchored;
    private long key;
    private int offset;
    private int firstTop;

    public boolean defer(boolean busy) {
        pending = busy;
        return busy;
    }

    public boolean hasPending() {
        return pending;
    }

    public void resetAnchor() {
        anchored = false;
        firstTop = Integer.MAX_VALUE;
    }

    public void consider(long candidate, int top, int bottom, int viewportTop, int viewportBottom, int candidateOffset) {
        if (bottom <= viewportTop || top >= viewportBottom || top >= firstTop) return;
        anchored = true;
        key = candidate;
        offset = candidateOffset;
        firstTop = top;
    }

    public int indexIn(List<Long> keys) {
        return anchored ? keys.indexOf(key) : -1;
    }

    public int offset() {
        return offset;
    }
}
