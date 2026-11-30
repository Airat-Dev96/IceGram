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
            "missing_since", "gift_date", "sender_id", "preview_path", "last_seen_at"};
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
                result.add(new ProfileGiftArchiveReconciler.Entry(cursor.getString(0), cursor.getString(1),
                        cursor.getString(2), cursor.getInt(3) != 0, cursor.getLong(4), cursor.getLong(5),
                        cursor.getInt(6), cursor.getLong(7), cursor.getString(8), cursor.getLong(9)));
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
            super(context, new File(context.getNoBackupFilesDir(), DATABASE_NAME).getAbsolutePath(), null, 2);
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
        }
        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) createDiagnostics(db);
        }
        private void createDiagnostics(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + DIAGNOSTICS + " (account_id INTEGER NOT NULL, owner_id INTEGER NOT NULL, " +
                    "option_enabled INTEGER NOT NULL, collected_at INTEGER NOT NULL, source_code TEXT NOT NULL, " +
                    "response_gift_count INTEGER NOT NULL, pagination_complete INTEGER NOT NULL, cache_code TEXT NOT NULL, " +
                    "reason_code TEXT NOT NULL, missing_marked INTEGER NOT NULL, PRIMARY KEY(account_id, owner_id))");
        }
    }
}
