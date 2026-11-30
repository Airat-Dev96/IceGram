package org.icegram.messenger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class DeletedTimelineMerge {
    public static final int LIMIT = 200;

    public interface Access<Message> {
        int id(Message message);
        int date(Message message);
        boolean history(Message message);
    }

    private DeletedTimelineMerge() {
    }

    public static boolean eligible(boolean enabled, boolean marking, boolean secret, boolean ttl,
                                   boolean excluded, boolean ambiguous, int account, int ownerAccount,
                                   long dialog, long ownerDialog) {
        return enabled && marking && !secret && !ttl && !excluded && !ambiguous
                && account == ownerAccount && dialog != 0 && dialog == ownerDialog;
    }

    public static int compare(int firstDate, int firstId, int secondDate, int secondId) {
        int dateOrder = Integer.compare(secondDate, firstDate);
        return dateOrder != 0 ? dateOrder : Integer.compare(secondId, firstId);
    }

    public static <Message> ArrayList<Message> merge(List<Message> real, List<Message> snapshots,
                                                    Access<Message> access, boolean olderComplete,
                                                    boolean newerComplete, int limit) {
        ArrayList<Message> result = new ArrayList<>();
        HashSet<Integer> ids = new HashSet<>();
        Message oldest = null;
        Message newest = null;
        for (Message message : real) {
            if (!access.history(message)) continue;
            if (ids.add(access.id(message))) result.add(message);
            if (oldest == null || compare(access.date(message), access.id(message), access.date(oldest), access.id(oldest)) > 0) oldest = message;
            if (newest == null || compare(access.date(message), access.id(message), access.date(newest), access.id(newest)) < 0) newest = message;
        }
        result.sort((first, second) -> compare(access.date(first), access.id(first), access.date(second), access.id(second)));
        ArrayList<Message> ordered = new ArrayList<>(snapshots);
        ordered.sort((first, second) -> compare(access.date(first), access.id(first), access.date(second), access.id(second)));
        int added = 0;
        int cap = Math.max(0, Math.min(LIMIT, limit));
        for (Message message : ordered) {
            if (added >= cap) break;
            if (!access.history(message) || ids.contains(access.id(message))) continue;
            if (oldest == null && !(olderComplete && newerComplete)) continue;
            if (oldest != null && !olderComplete && compare(access.date(message), access.id(message), access.date(oldest), access.id(oldest)) > 0) continue;
            if (newest != null && !newerComplete && compare(access.date(message), access.id(message), access.date(newest), access.id(newest)) < 0) continue;
            int position = result.size();
            for (int index = 0; index < result.size(); index++) {
                Message candidate = result.get(index);
                if (access.history(candidate) && compare(access.date(message), access.id(message), access.date(candidate), access.id(candidate)) < 0) {
                    position = index;
                    break;
                }
            }
            result.add(position, message);
            ids.add(access.id(message));
            added++;
        }
        for (int index = real.size() - 1; index >= 0; index--) {
            Message marker = real.get(index);
            if (access.history(marker)) continue;
            int position = result.size();
            for (int next = index + 1; next < real.size(); next++) {
                int anchor = result.indexOf(real.get(next));
                if (anchor >= 0) {
                    position = anchor;
                    break;
                }
            }
            result.add(position, marker);
        }
        return result;
    }
}
