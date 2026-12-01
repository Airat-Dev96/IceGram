import org.icegram.messenger.DeletedTimelineMerge;
import org.icegram.messenger.DeletedTimelinePositions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

public final class DeletedTimelineMergeTest {
    private static int checks;

    private static final class Message {
        final int id;
        final int date;
        Message(int id, int date) { this.id = id; this.date = date; }
    }

    private static final DeletedTimelineMerge.Access<Message> ACCESS = new DeletedTimelineMerge.Access<Message>() {
        public int id(Message message) { return message.id; }
        public int date(Message message) { return message.date; }
        public boolean history(Message message) { return message.id > 0; }
    };

    private static Message message(int id, int date) { return new Message(id, date); }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static List<Message> list(Message... messages) { return Arrays.asList(messages); }

    private static ArrayList<Message> merge(List<Message> real, List<Message> deleted, boolean older, boolean newer) {
        return DeletedTimelineMerge.merge(real, deleted, ACCESS, older, newer, 200);
    }

    private static void ids(List<Message> messages, int... expected) {
        check(messages.size() == expected.length, "size " + messages.size() + " != " + expected.length);
        for (int index = 0; index < expected.length; index++) check(messages.get(index).id == expected[index], "id at " + index);
    }

    private static void examples() {
        Message newest = message(40, 300);
        Message oldest = message(10, 100);
        List<Message> real = list(newest, oldest);
        List<Message> deleted = list(message(20, 200), message(30, 200), message(30, 200), message(40, 300), message(50, 400), message(5, 50));
        ids(merge(real, deleted, false, false), 40, 30, 20, 10);
        ids(merge(real, deleted, true, false), 40, 30, 20, 10, 5);
        ids(merge(real, deleted, false, true), 50, 40, 30, 20, 10);
        ids(merge(real, deleted, true, true), 50, 40, 30, 20, 10, 5);
        ids(merge(real, list(message(35, 300), message(45, 300), message(11, 100), message(9, 100)), false, false), 40, 35, 11, 10);
        ids(merge(Collections.emptyList(), deleted, false, true));
        ids(merge(Collections.emptyList(), deleted, true, true), 50, 40, 30, 20, 5);
        ids(merge(real, Collections.emptyList(), false, false), 40, 10);
        ids(merge(list(oldest, newest), deleted, false, false), 40, 30, 20, 10);
        ids(merge(list(newest, newest, oldest), deleted, false, false), 40, 30, 20, 10);
        check(real.get(0) == newest && real.get(1) == oldest, "real list not mutated");
        check(merge(real, deleted, true, true).get(1) == newest, "real object wins duplicate");
        Message unread = message(0, 100);
        Message pending = message(-1, 500);
        ids(merge(list(pending, newest, unread, oldest), deleted, false, false), -1, 40, 30, 20, 0, 10);
        ids(merge(list(message(3, 3 * 86400), message(1, 86400)), list(message(2, 2 * 86400)), false, false), 3, 2, 1);
        ids(DeletedTimelineMerge.merge(real, deleted, ACCESS, true, true, 0), 40, 10);
        ids(DeletedTimelineMerge.merge(real, deleted, ACCESS, true, true, -1), 40, 10);
        ArrayList<Message> many = new ArrayList<>();
        for (int id = 1; id <= 1000; id++) many.add(message(id, id));
        check(DeletedTimelineMerge.merge(Collections.emptyList(), many, ACCESS, true, true, 999).size() == 200, "hard cap");
    }

    private static void restrictions() {
        for (int mask = 0; mask < 64; mask++) {
            boolean enabled = (mask & 1) != 0;
            boolean marking = (mask & 2) != 0;
            boolean secret = (mask & 4) != 0;
            boolean ttl = (mask & 8) != 0;
            boolean excluded = (mask & 16) != 0;
            boolean ambiguous = (mask & 32) != 0;
            boolean expected = enabled && marking && !secret && !ttl && !excluded && !ambiguous;
            check(DeletedTimelineMerge.eligible(enabled, marking, secret, ttl, excluded, ambiguous, 0, 0, 50, 50) == expected, "policy " + mask);
        }
        check(!DeletedTimelineMerge.eligible(true, true, false, false, false, false, 0, 1, 50, 50), "account isolation");
        check(!DeletedTimelineMerge.eligible(true, true, false, false, false, false, 0, 0, 50, 51), "dialog isolation");
        check(!DeletedTimelineMerge.eligible(true, true, false, false, false, false, 0, 0, 0, 0), "zero dialog");
    }

    private static void positions() {
        Message first = message(4, 4);
        Message last = message(1, 1);
        Message date = message(0, 1);
        Message deleted = message(3, 3);
        DeletedTimelinePositions<Message> positions = new DeletedTimelinePositions<>();
        ArrayList<Message> real = new ArrayList<>(list(first, last, date));
        positions.set(real, list(message(5, 5), first, deleted, last, date, message(0, 0)));
        check(positions.displayIndex(0) == 1 && positions.displayIndex(1) == 3, "real to display");
        check(positions.realIndex(0) == 0 && positions.realIndex(2) == 1, "projection to nearest real");
        check(positions.realIndex(3) == 1 && positions.realIndex(6) == 3, "canonical end/count");
        check(positions.displayIndex(3) == 6, "canonical row count to display");
        check(positions.realIndex(-1) == -1 && positions.displayIndex(-1) == -1, "NO_POSITION preserved");
        check(positions.realIndex(7) == 4, "non-message footer mapping");
        real.remove(0);
        check(positions.displayIndex(1) == 3, "old layout survives canonical mutation until next rebuild");
        check(positions.realIndex(2, real) == 0, "deferred viewport maps to current canonical position");
        check(positions.realIndex(6, real) == 2, "deferred viewport count maps to current canonical count");
        positions.set(real, list(deleted, last, date));
        check(positions.displayIndex(0) == 1 && positions.realIndex(0) == 0, "rebuild after removal");
        positions.set(Collections.emptyList(), list(deleted, date));
        check(positions.realIndex(2) == 0 && positions.displayIndex(0) == 2, "snapshot-only chat canonical empty");
        positions.clear();
        check(positions.realIndex(0) == 0 && positions.displayIndex(0) == 0, "lifecycle reset");
    }

    private static void randomized() {
        Random random = new Random(2761);
        for (int iteration = 0; iteration < 600; iteration++) {
            ArrayList<Message> real = new ArrayList<>();
            ArrayList<Message> deleted = new ArrayList<>();
            for (int id = 1; id <= 80; id++) {
                Message message = message(id, random.nextInt(7) * 86400);
                if (random.nextBoolean()) real.add(message); else deleted.add(message);
                if (random.nextInt(6) == 0) deleted.add(message);
            }
            Collections.shuffle(real, random);
            Collections.shuffle(deleted, random);
            for (int boundaries = 0; boundaries < 4; boundaries++) {
                boolean older = (boundaries & 1) != 0;
                boolean newer = (boundaries & 2) != 0;
                List<Message> merged = merge(real, deleted, older, newer);
                HashSet<Integer> seen = new HashSet<>();
                Message previous = null;
                for (Message message : merged) {
                    check(seen.add(message.id), "random duplicates");
                    if (previous != null) check(DeletedTimelineMerge.compare(previous.date, previous.id, message.date, message.id) <= 0, "random ordering");
                    previous = message;
                }
                for (Message message : real) check(merged.contains(message), "all real objects retained");
                if (!real.isEmpty()) {
                    ArrayList<Message> ordered = new ArrayList<>(real);
                    ordered.sort((first, second) -> DeletedTimelineMerge.compare(first.date, first.id, second.date, second.id));
                    Message newest = ordered.get(0);
                    Message oldest = ordered.get(ordered.size() - 1);
                    for (Message message : merged) {
                        if (real.contains(message)) continue;
                        check(older || DeletedTimelineMerge.compare(message.date, message.id, oldest.date, oldest.id) <= 0, "older range");
                        check(newer || DeletedTimelineMerge.compare(message.date, message.id, newest.date, newest.id) >= 0, "newer range");
                    }
                }
                List<Message> reopened = merge(real, new ArrayList<>(deleted), older, newer);
                check(reopened.size() == merged.size(), "reopen size");
                for (int index = 0; index < merged.size(); index++) check(reopened.get(index).id == merged.get(index).id, "reopen order");
            }
        }
    }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 1) {
            ArrayList<Message> deleted = new ArrayList<>();
            for (String line : Files.readAllLines(Path.of(arguments[0]))) {
                String[] fields = line.split(",");
                deleted.add(message(Integer.parseInt(fields[0]), Integer.parseInt(fields[1])));
            }
            List<Message> restored = merge(list(message(40, 300), message(10, 100)), deleted, true, true);
            for (Message message : restored) System.out.println(message.id + "," + message.date);
            return;
        }
        examples();
        restrictions();
        positions();
        randomized();
        System.out.println("PASS: " + checks + " production merge/policy/position checks; randomized ranges and reopen");
    }
}
