package org.icegram.messenger;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

public final class DeletedTimelinePositions<Message> {
    private final IdentityHashMap<Message, Integer> displayPositions = new IdentityHashMap<>();
    private final IdentityHashMap<Message, Integer> realPositions = new IdentityHashMap<>();
    private List<Message> real = new ArrayList<>();
    private List<Message> display = new ArrayList<>();

    public void set(List<Message> real, List<Message> display) {
        this.real = new ArrayList<>(real);
        this.display = display;
        realPositions.clear();
        displayPositions.clear();
        for (int index = 0; index < real.size(); index++) realPositions.put(real.get(index), index);
        for (int index = 0; index < display.size(); index++) displayPositions.put(display.get(index), index);
    }

    public int displayIndex(int realIndex) {
        if (realIndex < 0) return realIndex;
        if (realIndex >= real.size()) return display.size() + realIndex - real.size();
        Integer position = displayPositions.get(real.get(realIndex));
        return position == null ? Math.min(realIndex, display.size()) : position;
    }

    public int realIndex(int displayIndex) {
        if (displayIndex < 0) return displayIndex;
        if (displayIndex >= display.size()) return real.size() + displayIndex - display.size();
        for (int index = displayIndex; index < display.size(); index++) {
            Integer position = realPositions.get(display.get(index));
            if (position != null) return position;
        }
        return Math.max(0, real.size() - 1);
    }

    public int realIndex(int displayIndex, List<Message> currentReal) {
        if (displayIndex < 0) return displayIndex;
        if (displayIndex >= display.size()) return currentReal.size() + displayIndex - display.size();
        IdentityHashMap<Message, Integer> currentPositions = new IdentityHashMap<>();
        for (int index = 0; index < currentReal.size(); index++) currentPositions.put(currentReal.get(index), index);
        for (int index = displayIndex; index < display.size(); index++) {
            Integer position = currentPositions.get(display.get(index));
            if (position != null) return position;
        }
        return Math.max(0, currentReal.size() - 1);
    }

    public void clear() {
        realPositions.clear();
        displayPositions.clear();
        real = new ArrayList<>();
        display = new ArrayList<>();
    }
}
