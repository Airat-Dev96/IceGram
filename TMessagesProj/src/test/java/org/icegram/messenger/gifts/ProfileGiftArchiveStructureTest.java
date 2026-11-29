package org.icegram.messenger.gifts;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProfileGiftArchiveStructureTest {
    @Test
    public void archiveAddsNoNetworkOrRevealRequestsAndDatabaseIsNotBackedUp() throws IOException {
        Path project = findProjectDirectory();
        String controller = Files.readString(project.resolve("src/main/java/org/icegram/messenger/gifts/ProfileGiftArchiveController.java"));
        String store = Files.readString(project.resolve("src/main/java/org/icegram/messenger/gifts/ProfileGiftArchiveStore.java"));
        String backupAgent = Files.readString(project.resolve("src/main/java/org/telegram/messenger/BackupAgent.java"));

        assertFalse(controller.contains("ConnectionsManager"));
        assertFalse(controller.contains("sendRequest"));
        assertFalse(controller.contains("getSavedStarGifts"));
        assertFalse(controller.toLowerCase().contains("reveal"));
        assertFalse(store.contains("ConnectionsManager"));
        assertFalse(store.contains("sendRequest"));
        assertTrue(store.contains("icegram_profile_gifts.db"));
        assertFalse(backupAgent.contains("icegram_profile_gifts.db"));
        assertTrue(store.contains("sender_id"));
        assertTrue(store.contains("getNoBackupFilesDir()"));
        assertTrue(store.contains("PRIMARY KEY(account_id, owner_id, gift_key)"));
        assertFalse(store.contains("message_text"));
    }

    private static Path findProjectDirectory() {
        Path path = Path.of("").toAbsolutePath();
        while (path != null) {
            if (Files.exists(path.resolve("src/main/java/org/icegram/messenger/gifts/ProfileGiftArchiveController.java"))) {
                return path;
            }
            path = path.getParent();
        }
        throw new IllegalStateException("Could not locate TMessagesProj sources");
    }
}
