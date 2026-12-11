package org.purejava.   secret;

import org.freedesktop.dbus.DBusPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.purejava.secret.api.Collection;
import org.purejava.secret.api.DBusMessageHandler;
import org.purejava.secret.api.Static;
import org.purejava.secret.api.Util;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class UnlockPromptTest {

    private static <T> T requireSuccess(
        DBusMessageHandler.DBusResult<T> result,
        String message) {

        return switch (result) {
            case DBusMessageHandler.DBusResult.Success<T> success -> success.value();

            case DBusMessageHandler.DBusResult.Failure<T> failure -> fail(message, failure.error());
        };
    }

    private static final String LABEL = "TESTPromptGivePWandDismissLater";
    private static final String NAME = "testpromptgivepwanddismisslater";

    private Context context;

    @BeforeEach
    void beforeEach() {
        context = new Context();
        context.ensureService();
    }

    @Test
    @DisplayName("Create collection, lock and unlock it, but dismiss the prompt")
        // This collection should be created with a password
        // and the following unlock prompt shoud be dismissed.
        // On kwalletd and oo7 it comes up again and should then be confirmed.
    void createCollectionAndTestPrompt() {
        var properties = Collection.createProperties(LABEL);
        var createCollectionResult = requireSuccess(
            context.service.createCollection(properties, ""),
            "Failed to create collection"
        );
        DBusPath collectionPath = createCollectionResult.a;
        DBusPath collectionPrompt = createCollectionResult.b;
        assertEquals("/", collectionPath.getPath());
        DBusPath promptResult =
            Util.promptAndGetResultAsDBusPath(collectionPrompt);
        var provider = SecretServiceProvider.detect();
        switch (provider) {
            case KWALLET, GNOME_KEYRING ->
                assertEquals(Static.DBusPath.COLLECTION + "/" + LABEL, promptResult.getPath());
            case OO7 -> assertEquals(Static.DBusPath.COLLECTION + "/" + NAME, promptResult.getPath());
            default -> fail("Unsupported Secret Service provider");
        }
        var myCollection = new Collection(promptResult);
        boolean initiallyLocked = requireSuccess(
            myCollection.isLocked(),
            "Failed to determine initial collection lock state"
        );
        assertFalse(initiallyLocked);
        List<DBusPath> toLock = new ArrayList<>();
        toLock.add(promptResult);
        requireSuccess(
            context.service.lock(toLock),
            "Failed to lock collection"
        );
        boolean locked = requireSuccess(
            myCollection.isLocked(),
            "Failed to determine collection lock state"
        );
        assertTrue(locked);
        var unlockResult = requireSuccess(
            context.service.unlock(toLock),
            "Failed to unlock collection"
        );
        DBusPath unlockPrompt = unlockResult.b;
        assertNotEquals("/", unlockPrompt.getPath());
        var unlocked =
            Util.promptAndGetResultAsArrayList(unlockPrompt);
        switch (provider) {
            case KWALLET -> {
                assertFalse(unlocked.isEmpty());
                assertEquals("/", unlocked.getFirst().getPath());
                // Unlock again; otherwise the collection cannot be deleted
                unlockResult = requireSuccess(
                    context.service.unlock(toLock),
                    "Failed to unlock collection"
                );
                unlockPrompt = unlockResult.b;
                assertNotEquals("/", unlockPrompt.getPath());
                unlocked =
                    Util.promptAndGetResultAsArrayList(unlockPrompt);
                assertFalse(unlocked.isEmpty());
                assertEquals(Static.DBusPath.COLLECTION + "/" + LABEL, unlocked.getFirst().getPath());
            }
            case OO7 -> {
                assertTrue(unlocked.isEmpty());
                // Unlock again; otherwise the collection cannot be deleted
                unlockResult = requireSuccess(
                    context.service.unlock(toLock),
                    "Failed to unlock collection"
                );
                unlockPrompt = unlockResult.b;
                assertNotEquals("/", unlockPrompt.getPath());
                unlocked =
                    Util.promptAndGetResultAsArrayList(unlockPrompt);
                assertFalse(unlocked.isEmpty());
                assertEquals(Static.DBusPath.COLLECTION + "/" + NAME, unlocked.getFirst().getPath());
            }
            case GNOME_KEYRING -> assertTrue(unlocked.isEmpty());
            default -> fail("Unsupported Secret Service provider");
        }
        DBusPath deletePrompt = requireSuccess(
            myCollection.delete(),
            "Failed to delete collection"
        );
        assertEquals("/", deletePrompt.getPath());
    }
}
