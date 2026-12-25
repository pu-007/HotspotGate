package com.hotspotgate.chopindhcp;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/** Shared, durable lease state for the Vector hook and HotspotGate app. */
public final class ReservationProvider extends ContentProvider {
    public static final Uri URI = Uri.parse(
            "content://com.hotspotgate.chopindhcp.reservations/leases");
    public static final String EXTRA_RESERVATIONS = "reservations";
    public static final String EXTRA_MAC = "mac";
    public static final String EXTRA_IP = "ip";
    public static final String EXTRA_MANUAL = "manual";
    public static final String EXTRA_HOSTNAME = "hostname";
    public static final String EXTRA_LAST_SEEN = "lastSeenAt";
    public static final String EXTRA_FIRST_SEEN = "firstSeenAt";

    private static final String TABLE = "leases";
    private static final long AUTO_RETENTION_MS = 90L * 24 * 60 * 60 * 1000;
    private static final Pattern MAC = Pattern.compile("[0-9a-f]{2}(:[0-9a-f]{2}){5}");
    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);
    private Database database;

    static {
        MATCHER.addURI("com.hotspotgate.chopindhcp.reservations", "leases", 1);
    }

    @Override
    public boolean onCreate() {
        database = new Database(providerContext());
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        if (MATCHER.match(uri) != 1 || !isTrustedCaller()) return null;
        purgeExpiredAutomaticLeases();
        return database.getReadableDatabase().query(TABLE, projection, selection,
                selectionArgs, null, null, sortOrder);
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd.hotspotgate.dhcp-lease";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Use call() to update reservations");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Use call() to update reservations");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Use call() to update reservations");
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!isTrustedCaller()) return error("调用方不受信任");
        Bundle input = extras == null ? Bundle.EMPTY : extras;
        switch (method) {
            case "list":
                return list();
            case "lookup":
                return lookup(normalizeMac(input.getString(EXTRA_MAC)));
            case "reserve":
                return reserve(input);
            case "learn":
                return learn(input);
            case "remove":
                return remove(normalizeMac(input.getString(EXTRA_MAC)));
            case "hookStarted":
                requireSystemCaller();
                requireContext().getSharedPreferences("hook-status", Context.MODE_PRIVATE)
                        .edit().putLong("last_started", System.currentTimeMillis()).apply();
                return status();
            case "status":
                return status();
            default:
                return error("未知操作");
        }
    }

    private Bundle list() {
        purgeExpiredAutomaticLeases();
        ArrayList<Bundle> rows = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query(
                TABLE, null, null, null, null, null, "ip ASC")) {
            while (cursor.moveToNext()) rows.add(fromCursor(cursor));
        }
        Bundle result = new Bundle();
        result.putParcelableArrayList(EXTRA_RESERVATIONS, rows);
        result.putBoolean("ok", true);
        return result;
    }

    private Bundle lookup(String mac) {
        if (mac == null) return error("MAC 地址无效");
        purgeExpiredAutomaticLeases();
        try (Cursor cursor = database.getReadableDatabase().query(
                TABLE, null, "mac = ?", new String[]{mac}, null, null, null)) {
            if (cursor.moveToFirst()) {
                Bundle result = fromCursor(cursor);
                result.putBoolean("ok", true);
                return result;
            }
        }
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        result.putBoolean("found", false);
        return result;
    }

    private Bundle reserve(Bundle input) {
        String mac = normalizeMac(input.getString(EXTRA_MAC));
        String ip = input.getString(EXTRA_IP, "").trim();
        if (mac == null || !isUsableIp(ip)) return error("MAC 或 IPv4 地址无效");
        long now = System.currentTimeMillis();
        ContentValues values = new ContentValues();
        values.put("mac", mac);
        values.put("ip", ip);
        values.put("manual", 1);
        values.put("first_seen", now);
        values.put("last_seen", now);
        values.put("hostname", input.getString(EXTRA_HOSTNAME, ""));
        return write(values);
    }

    private Bundle learn(Bundle input) {
        String mac = normalizeMac(input.getString(EXTRA_MAC));
        String ip = input.getString(EXTRA_IP, "").trim();
        if (mac == null || !isUsableIp(ip)) return error("MAC 或 IPv4 地址无效");
        long now = System.currentTimeMillis();
        String hostname = input.getString(EXTRA_HOSTNAME, "");
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            Bundle existing = lookupInTransaction(db, mac);
            if (existing != null) {
                ContentValues update = new ContentValues();
                update.put("last_seen", now);
                if (!hostname.isEmpty()) update.put("hostname", hostname);
                db.update(TABLE, update, "mac = ?", new String[]{mac});
                db.setTransactionSuccessful();
                return existing;
            }
            ContentValues values = new ContentValues();
            values.put("mac", mac);
            values.put("ip", ip);
            values.put("manual", 0);
            values.put("first_seen", now);
            values.put("last_seen", now);
            values.put("hostname", hostname);
            if (db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1) {
                return error("这个地址已经被另一台设备保留");
            }
            db.setTransactionSuccessful();
            Bundle result = fromValues(values);
            result.putBoolean("ok", true);
            result.putBoolean("found", true);
            return result;
        } finally {
            db.endTransaction();
        }
    }

    private Bundle write(ContentValues values) {
        SQLiteDatabase db = database.getWritableDatabase();
        String mac = values.getAsString("mac");
        String ip = values.getAsString("ip");
        db.beginTransaction();
        try {
            try (Cursor conflict = db.query(TABLE, new String[]{"mac"}, "ip = ? AND mac != ?",
                    new String[]{ip, mac}, null, null, null)) {
                if (conflict.moveToFirst()) return error("这个地址已经被另一台设备保留");
            }
            Bundle current = lookupInTransaction(db, mac);
            if (current != null) values.put("first_seen", current.getLong(EXTRA_FIRST_SEEN));
            long row = db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
            if (row == -1) return error("保存 DHCP 保留失败");
            db.setTransactionSuccessful();
            Bundle result = fromValues(values);
            result.putBoolean("ok", true);
            return result;
        } finally {
            db.endTransaction();
        }
    }

    private Bundle remove(String mac) {
        if (mac == null) return error("MAC 地址无效");
        database.getWritableDatabase().delete(TABLE, "mac = ?", new String[]{mac});
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        return result;
    }

    private Bundle status() {
        SharedPreferences preferences = requireContext()
                .getSharedPreferences("hook-status", Context.MODE_PRIVATE);
        long started = preferences.getLong("last_started", 0L);
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        result.putBoolean("hookStarted", started > 0L);
        result.putLong("hookStartedAt", started);
        return result;
    }

    private Bundle lookupInTransaction(SQLiteDatabase db, String mac) {
        try (Cursor cursor = db.query(TABLE, null, "mac = ?", new String[]{mac},
                null, null, null)) {
            return cursor.moveToFirst() ? fromCursor(cursor) : null;
        }
    }

    private void purgeExpiredAutomaticLeases() {
        database.getWritableDatabase().delete(TABLE, "manual = 0 AND last_seen < ?",
                new String[]{Long.toString(System.currentTimeMillis() - AUTO_RETENTION_MS)});
    }

    private static Bundle fromCursor(Cursor cursor) {
        Bundle row = new Bundle();
        row.putString(EXTRA_MAC, cursor.getString(cursor.getColumnIndexOrThrow("mac")));
        row.putString(EXTRA_IP, cursor.getString(cursor.getColumnIndexOrThrow("ip")));
        row.putBoolean(EXTRA_MANUAL, cursor.getInt(cursor.getColumnIndexOrThrow("manual")) != 0);
        row.putLong(EXTRA_FIRST_SEEN, cursor.getLong(cursor.getColumnIndexOrThrow("first_seen")));
        row.putLong(EXTRA_LAST_SEEN, cursor.getLong(cursor.getColumnIndexOrThrow("last_seen")));
        row.putString(EXTRA_HOSTNAME, cursor.getString(cursor.getColumnIndexOrThrow("hostname")));
        row.putBoolean("found", true);
        return row;
    }

    private static Bundle fromValues(ContentValues values) {
        Bundle row = new Bundle();
        row.putString(EXTRA_MAC, values.getAsString("mac"));
        row.putString(EXTRA_IP, values.getAsString("ip"));
        row.putBoolean(EXTRA_MANUAL, values.getAsInteger("manual") != 0);
        row.putLong(EXTRA_FIRST_SEEN, values.getAsLong("first_seen"));
        row.putLong(EXTRA_LAST_SEEN, values.getAsLong("last_seen"));
        row.putString(EXTRA_HOSTNAME, values.getAsString("hostname"));
        row.putBoolean("found", true);
        return row;
    }

    private boolean isTrustedCaller() {
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID || uid == Process.ROOT_UID) return true;
        String[] packages = providerContext().getPackageManager().getPackagesForUid(uid);
        if (packages == null) return false;
        for (String name : packages) {
            if ("com.hotspotgate.app".equals(name)
                    || "com.hotspotgate.chopindhcp".equals(name)) return true;
        }
        return false;
    }

    private static void requireSystemCaller() {
        int uid = Binder.getCallingUid();
        if (uid != Process.SYSTEM_UID && uid != Process.ROOT_UID) {
            throw new SecurityException("Only the system DHCP process may mark the hook active");
        }
    }

    private Context providerContext() {
        Context context = getContext();
        if (context == null) throw new IllegalStateException("Provider is not attached");
        return context;
    }

    private static String normalizeMac(String value) {
        if (value == null) return null;
        String mac = value.toLowerCase(Locale.ROOT);
        return MAC.matcher(mac).matches() ? mac : null;
    }

    private static boolean isUsableIp(String value) {
        if (value == null) return false;
        String[] octets = value.split("[.]", -1);
        if (octets.length != 4) return false;
        try {
            int[] parts = new int[4];
            for (int index = 0; index < parts.length; index++) {
                if (octets[index].isEmpty() || (octets[index].length() > 1 && octets[index].charAt(0) == '0')) return false;
                parts[index] = Integer.parseInt(octets[index]);
                if (parts[index] < 0 || parts[index] > 255) return false;
            }
            return parts[0] == 192 && parts[1] == 168 && parts[2] == 104
                    && parts[3] > 0 && parts[3] < 255 && parts[3] != 95;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static Bundle error(String message) {
        Bundle result = new Bundle();
        result.putBoolean("ok", false);
        result.putString("error", message);
        return result;
    }

    private static final class Database extends SQLiteOpenHelper {
        Database(Context context) {
            super(context, "chopin-dhcp.db", null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE leases ("
                    + "mac TEXT NOT NULL PRIMARY KEY, "
                    + "ip TEXT NOT NULL UNIQUE, "
                    + "manual INTEGER NOT NULL, "
                    + "first_seen INTEGER NOT NULL, "
                    + "last_seen INTEGER NOT NULL, "
                    + "hostname TEXT NOT NULL DEFAULT '')");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            throw new IllegalStateException("Unexpected DHCP database upgrade");
        }
    }
}
