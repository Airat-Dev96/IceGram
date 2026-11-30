/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ProfileGiftArchiveStore {
    public static final String DATABASE_NAME = "icegram_profile_gifts.db";
    private static final String TABLE = "profile_gift_archive";
    private static final String DIAGNOSTICS = "profile_gift_archive_diagnostics";
    private static final String[] COLUMNS = {"gift_key", "title", "slug", "sender_hidden", "first_seen_at",
            "missing_since", "gift_date", "sender_id", "preview_path", "last_seen_at",
            "gift_type", "gift_id", "gift_number", "saved_id", "message_id", "fallback_key", "stars",
            "convert_stars", "can_upgrade", "upgrade_stars", "limited", "availability_remains",
            "availability_total", "availability_issued", "preview_document_id", "preview_cache_key", "sender_name",
            "sender_username", "gift_text", "gift_entities", "gift_snapshot", "saved_gift_tl", "saved_gift_version"};
    private static Helper instance;
    private ProfileGiftArchiveStore() {
    }

    private static synchronized SQLiteDatabase database(Context context) {
        if (instance == null) instance = new Helper(context.getApplicationContext());
        return instance.getWritableDatabase();
    }

    private static String[] ownerArgs(long account, long owner) {
        return new String[]{Long.toString(account), Long.toString(owner)};
    }

    public static void applySnapshot(Context context, long account, long owner,
            List<ProfileGiftArchiveReconciler.Entry> observed, boolean complete, int days,
            int perProfileLimit, int totalLimit, long now) {
        SQLiteDatabase db = database(context);
        db.beginTransaction();
        try {
            Map<String, ProfileGiftArchiveReconciler.Entry> existing = new HashMap<>();
            for (ProfileGiftArchiveReconciler.Entry entry : read(db, account, owner)) existing.put(entry.giftKey, entry);
            ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                    existing, false, observed, true, complete, now, days);
            db.delete(TABLE, "account_id = ? AND owner_id = ?", ownerArgs(account, owner));
            for (ProfileGiftArchiveReconciler.Entry entry : result.entries.values()) {
                ContentValues values = new ContentValues();
                values.put("account_id", account);
                values.put("owner_id", owner);
                values.put("gift_key", entry.giftKey);
                values.put("title", entry.title);
                values.put("slug", entry.slug);
                values.put("gift_date", entry.giftDate);
                values.put("sender_hidden", entry.senderHidden ? 1 : 0);
                values.put("sender_id", entry.senderHidden ? 0 : entry.senderId);
                values.put("preview_path", entry.previewPath);
                values.put("first_seen_at", entry.firstSeenAt);
                values.put("last_seen_at", entry.lastSeenAt);
                values.put("status", entry.isMissing() ? "missing" : "visible");
                values.put("missing_since", entry.missingAt);
                values.put("gift_type", entry.details.type);
                values.put("gift_id", entry.details.giftId);
                values.put("gift_number", entry.details.number);
                values.put("saved_id", entry.details.savedId);
                values.put("message_id", entry.details.messageId);
                values.put("fallback_key", entry.details.fallbackKey);
                values.put("stars", entry.details.stars);
                values.put("convert_stars", entry.details.convertStars);
                values.put("can_upgrade", entry.details.canUpgrade ? 1 : 0);
                values.put("upgrade_stars", entry.details.upgradeStars);
                values.put("limited", entry.details.limited ? 1 : 0);
                values.put("availability_remains", entry.details.availabilityRemains);
                values.put("availability_total", entry.details.availabilityTotal);
                values.put("availability_issued", entry.details.availabilityIssued);
                values.put("preview_document_id", entry.details.previewDocumentId);
                values.put("preview_cache_key", entry.details.previewCacheKey);
                values.put("sender_name", entry.details.senderName);
                values.put("sender_username", entry.details.senderUsername);
                values.put("gift_text", entry.details.text);
                values.put("gift_entities", entry.details.entities);
                values.put("gift_snapshot", entry.details.snapshot);
                values.put("saved_gift_tl", entry.details.savedGiftTl);
                values.put("saved_gift_version", entry.details.savedGiftVersion);
                db.insertOrThrow(TABLE, null, values);
            }
            trim(db, days, perProfileLimit, totalLimit, now);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static List<ProfileGiftArchiveReconciler.Entry> read(SQLiteDatabase db, long account, long owner) {
        ArrayList<ProfileGiftArchiveReconciler.Entry> result = new ArrayList<>();
        try (Cursor cursor = db.query(TABLE, COLUMNS, "account_id = ? AND owner_id = ?",
                ownerArgs(account, owner), null, null, "status DESC, missing_since DESC, gift_date DESC, gift_key ASC")) {
            while (cursor.moveToNext()) {
                ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
                details.type = cursor.getString(10);
                details.giftId = cursor.getLong(11);
                details.number = cursor.getInt(12);
                details.savedId = cursor.getLong(13);
                details.messageId = cursor.getInt(14);
                details.fallbackKey = cursor.getString(15);
                details.stars = cursor.getLong(16);
                details.convertStars = cursor.getLong(17);
                details.canUpgrade = cursor.getInt(18) != 0;
                details.upgradeStars = cursor.getLong(19);
                details.limited = cursor.getInt(20) != 0;
                details.availabilityRemains = cursor.getInt(21);
                details.availabilityTotal = cursor.getInt(22);
                details.availabilityIssued = cursor.getInt(23);
                details.previewDocumentId = cursor.getLong(24);
                details.previewCacheKey = cursor.getString(25);
                details.senderName = cursor.getString(26);
                details.senderUsername = cursor.getString(27);
                details.text = cursor.getString(28);
                details.entities = cursor.getBlob(29);
                details.snapshot = cursor.getBlob(30);
                details.savedGiftTl = cursor.getBlob(31);
                details.savedGiftVersion = cursor.getInt(32);
                result.add(new ProfileGiftArchiveReconciler.Entry(cursor.getString(0), cursor.getString(1),
                        cursor.getString(2), cursor.getInt(3) != 0, cursor.getLong(4), cursor.getLong(5),
                        cursor.getInt(6), cursor.getLong(7), cursor.getString(8), cursor.getLong(9), details));
            }
        }
        return result;
    }

    public static List<ProfileGiftArchiveReconciler.Entry> loadEntries(Context context, long account, long owner,
            int days, int perProfileLimit, int totalLimit, long now) {
        SQLiteDatabase db = database(context);
        trim(db, days, perProfileLimit, totalLimit, now);
        return read(db, account, owner);
    }

    public static void saveDiagnostic(Context context, long account, long owner,
            ProfileGiftArchiveDiagnostic diagnostic) {
        SQLiteDatabase db = database(context);
        ContentValues values = new ContentValues();
        values.put("account_id", account);
        values.put("owner_id", owner);
        values.put("option_enabled", diagnostic.optionEnabled ? 1 : 0);
        values.put("collected_at", diagnostic.collectedAt);
        values.put("source_code", diagnostic.source.code);
        values.put("response_gift_count", diagnostic.responseGiftCount);
        values.put("pagination_complete", diagnostic.paginationComplete ? 1 : 0);
        values.put("cache_code", diagnostic.cache.code);
        values.put("reason_code", diagnostic.reason == null ? "" : diagnostic.reason.code);
        values.put("missing_marked", diagnostic.missingMarked ? 1 : 0);
        db.insertWithOnConflict(DIAGNOSTICS, null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public static ProfileGiftArchiveDiagnostic loadDiagnostic(Context context, long account, long owner) {
        SQLiteDatabase db = database(context);
        try (Cursor cursor = db.query(DIAGNOSTICS,
                new String[]{"option_enabled", "collected_at", "source_code", "response_gift_count",
                        "pagination_complete", "cache_code", "reason_code", "missing_marked"},
                "account_id = ? AND owner_id = ?", ownerArgs(account, owner), null, null, null)) {
            if (!cursor.moveToFirst()) return null;
            int visible = count(db, account, owner, "visible");
            int missing = count(db, account, owner, "missing");
            return new ProfileGiftArchiveDiagnostic(cursor.getInt(0) != 0, cursor.getLong(1),
                    ProfileGiftArchiveDiagnostic.Source.fromCode(cursor.getString(2)), cursor.getInt(3),
                    cursor.getInt(4) != 0, ProfileGiftArchiveDiagnostic.Cache.fromCode(cursor.getString(5)),
                    ProfileGiftArchiveDiagnostic.Reason.fromCode(cursor.getString(6)), cursor.getInt(7) != 0,
                    visible, missing);
        }
    }

    private static int count(SQLiteDatabase db, long account, long owner, String status) {
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + TABLE +
                " WHERE account_id = ? AND owner_id = ? AND status = ?",
                new String[]{Long.toString(account), Long.toString(owner), status})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    public static List<ProfileSummary> loadProfiles(Context context, long account,
            int days, int perProfileLimit, int totalLimit, long now) {
        SQLiteDatabase db = database(context);
        trim(db, days, perProfileLimit, totalLimit, now);
        ArrayList<ProfileSummary> result = new ArrayList<>();
        try (Cursor cursor = db.rawQuery("SELECT owner_id, COUNT(*) FROM " + TABLE +
                " WHERE account_id = ? GROUP BY owner_id ORDER BY MAX(last_seen_at) DESC",
                new String[]{Long.toString(account)})) {
            while (cursor.moveToNext()) result.add(new ProfileSummary(cursor.getLong(0), cursor.getInt(1)));
        }
        return result;
    }

    public static void removeEntry(Context context, long account, long owner, String giftKey) {
        database(context).delete(TABLE, "account_id = ? AND owner_id = ? AND gift_key = ?",
                new String[]{Long.toString(account), Long.toString(owner), giftKey});
    }

    public static void clearProfile(Context context, long account, long owner) {
        SQLiteDatabase db = database(context);
        db.delete(TABLE, "account_id = ? AND owner_id = ?", ownerArgs(account, owner));
        db.delete(DIAGNOSTICS, "account_id = ? AND owner_id = ?", ownerArgs(account, owner));
    }

    public static void clearAccount(Context context, long account) {
        SQLiteDatabase db = database(context);
        String[] args = new String[]{Long.toString(account)};
        db.delete(TABLE, "account_id = ?", args);
        db.delete(DIAGNOSTICS, "account_id = ?", args);
    }

    public static void clearAll(Context context) {
        SQLiteDatabase db = database(context);
        db.delete(TABLE, null, null);
        db.delete(DIAGNOSTICS, null, null);
    }

    public static void trim(Context context, int days, int perProfileLimit, int totalLimit, long now) {
        trim(database(context), days, perProfileLimit, totalLimit, now);
    }

    private static void trim(SQLiteDatabase db, int days, int perProfileLimit, int totalLimit, long now) {
        if (days > 0) db.delete(TABLE, "last_seen_at <= ?", new String[]{Long.toString(now - days * 86400L)});
        db.execSQL("DELETE FROM " + TABLE + " WHERE rowid IN (SELECT outer_row.rowid FROM " + TABLE +
                " outer_row WHERE (SELECT COUNT(*) FROM " + TABLE + " inner_row WHERE " +
                "inner_row.account_id = outer_row.account_id AND inner_row.owner_id = outer_row.owner_id AND " +
                "(inner_row.last_seen_at > outer_row.last_seen_at OR " +
                "(inner_row.last_seen_at = outer_row.last_seen_at AND inner_row.rowid > outer_row.rowid))) >= " +
                Math.max(1, perProfileLimit) + ")");
        db.execSQL("DELETE FROM " + TABLE + " WHERE rowid NOT IN (SELECT rowid FROM " + TABLE +
                " ORDER BY last_seen_at DESC, rowid DESC LIMIT " + Math.max(1, totalLimit) + ")");
    }

    public static final class ProfileSummary {
        public final long profileId;
        public final int missingCount;
        public ProfileSummary(long profileId, int count) {
            this.profileId = profileId;
            this.missingCount = count;
        }
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) {
            super(context, new File(context.getNoBackupFilesDir(), DATABASE_NAME).getAbsolutePath(), null, 4);
        }
        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " (account_id INTEGER NOT NULL, owner_id INTEGER NOT NULL, " +
                    "gift_key TEXT NOT NULL, title TEXT NOT NULL, slug TEXT NOT NULL, gift_date INTEGER NOT NULL, " +
                    "sender_id INTEGER NOT NULL, sender_hidden INTEGER NOT NULL, preview_path TEXT NOT NULL, " +
                    "first_seen_at INTEGER NOT NULL, last_seen_at INTEGER NOT NULL, status TEXT NOT NULL, " +
                    "missing_since INTEGER NOT NULL, PRIMARY KEY(account_id, owner_id, gift_key))");
            db.execSQL("CREATE INDEX profile_gift_archive_seen ON " + TABLE + "(account_id, owner_id, last_seen_at)");
            createDiagnostics(db);
            addGiftDetails(db);
            addSavedGiftTl(db);
        }
        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) createDiagnostics(db);
            if (oldVersion < 3) addGiftDetails(db);
            if (oldVersion < 4) addSavedGiftTl(db);
        }
        private void addGiftDetails(SQLiteDatabase db) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_type TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_number INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN saved_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN message_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN fallback_key TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN stars INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN convert_stars INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN can_upgrade INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN upgrade_stars INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN limited INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN availability_remains INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN availability_total INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN availability_issued INTEGER NOT NULL DEFAULT -1");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN preview_document_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN preview_cache_key TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN sender_name TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN sender_username TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_text TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_entities BLOB NOT NULL DEFAULT X''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN gift_snapshot BLOB NOT NULL DEFAULT X''");
        }
        private void addSavedGiftTl(SQLiteDatabase db) {
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN saved_gift_tl BLOB NOT NULL DEFAULT X''");
            db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN saved_gift_version INTEGER NOT NULL DEFAULT 0");
        }
        private void createDiagnostics(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + DIAGNOSTICS + " (account_id INTEGER NOT NULL, owner_id INTEGER NOT NULL, " +
                    "option_enabled INTEGER NOT NULL, collected_at INTEGER NOT NULL, source_code TEXT NOT NULL, " +
                    "response_gift_count INTEGER NOT NULL, pagination_complete INTEGER NOT NULL, cache_code TEXT NOT NULL, " +
                    "reason_code TEXT NOT NULL, missing_marked INTEGER NOT NULL, PRIMARY KEY(account_id, owner_id))");
        }
    }
}
