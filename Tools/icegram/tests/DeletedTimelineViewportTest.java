import java.util.Arrays;
import org.icegram.messenger.DeletedTimelineViewport;

public final class DeletedTimelineViewportTest {
    private static int checks;

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("viewport check " + checks);
    }

    public static void main(String[] arguments) {
        DeletedTimelineViewport viewport = new DeletedTimelineViewport();
        check(!viewport.hasPending());
        for (int index = 0; index < 10000; index++) {
            check(viewport.defer(true));
            check(viewport.hasPending());
        }
        check(!viewport.defer(false));
        check(!viewport.hasPending());
        viewport.resetAnchor();
        viewport.consider(10, 100, 160, 20, 600, 440);
        viewport.consider(20, -20, 80, 20, 600, 520);
        viewport.consider(30, -100, 0, 20, 600, 600);
        viewport.consider(40, 610, 710, 20, 600, -110);
        check(viewport.indexIn(Arrays.asList(10L, 20L)) == 1);
        check(viewport.indexIn(Arrays.asList(5L, 8L, 10L, 20L)) == 3);
        check(viewport.offset() == 520);
        check(viewport.indexIn(Arrays.asList(10L)) == -1);
        viewport.resetAnchor();
        check(viewport.indexIn(Arrays.asList(20L)) == -1);
        System.out.println("DeletedTimelineViewport: " + checks + " checks passed");
    }
}
