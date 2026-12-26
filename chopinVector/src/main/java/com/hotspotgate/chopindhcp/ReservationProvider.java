package com.hotspotgate.chopindhcp;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.os.IBinder;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import java.util.HashMap;
import java.util.Map;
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
    private volatile IBinder hook;
    private long lastSnapshot;
    private boolean attached() {
        return hook != null && hook.isBinderAlive()
                && android.os.SystemClock.elapsedRealtime() - lastSnapshot < LeasePolicy.SNAPSHOT_TTL;
    }
    private static final long AUTO_RETENTION_MS = 90L * 24 * 60 * 60 * 1000;
    private static final Pattern MAC = Pattern.compile("[0-9a-f]{2}(:[0-9a-f]{2}){5}");
    private Database database;
    private final Map<String, String> occupants = new HashMap<>();

    @Override public boolean onCreate() {
        return true;
    }

    private boolean openStorage() {
        if (database != null) return true;
        Context context = providerContext();
        Context storage = context.createDeviceProtectedStorageContext();
        // Preview 1.0 stored the database in credential-protected storage.
        if (!storage.getDatabasePath("chopin-dhcp.db").exists()) {
            // Do not mask a locked preview database with a new, empty database.
            if (!context.getSystemService(android.os.UserManager.class).isUserUnlocked()) return false;
            if (context.getDatabasePath("chopin-dhcp.db").exists()
                    && !storage.moveDatabaseFrom(context, "chopin-dhcp.db")) return false;
        }
        database = new Database(storage);
        return true;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        return null;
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

    @Override public synchronized Bundle call(String method, String arg, Bundle extras) {
        if (!isTrustedCaller()) return error("调用方不受信任");
        if (!openStorage()) return error("请先解锁手机以迁移地址保留数据");
        Bundle input = extras == null ? Bundle.EMPTY : extras;
        if ("status".equals(method)) return status();
        if ("detach".equals(method)) {
            requireSystemCaller();
            if (hook == input.getBinder("token")) hook = null;
            return status();
        }
        if ("snapshot".equals(method)) {
            requireSystemCaller();
            IBinder token = input.getBinder("token");
            if (token == null) return error("缺少 DHCP 服务令牌");
            hook = token;
            lastSnapshot = android.os.SystemClock.elapsedRealtime();
            Bundle active = input.getBundle("active");
            occupants.clear();
            if (active != null) {
                for (String ip : active.keySet()) occupants.put(ip, active.getString(ip));
            }
            return list();
        }
        String mac = normalizeMac(input.getString(EXTRA_MAC, arg));
        switch (method) {
            case "list": return list();
            case "lookup": {
                Bundle result = lookup(mac);
                if (attached()) {
                    for (Map.Entry<String, String> lease : occupants.entrySet()) {
                        if (lease.getValue().equals(mac)) result.putString("activeIp", lease.getKey());
                    }
                }
                return result;
            }
            case "reserve": return reserve(input, mac);
            case "learn":
                requireSystemCaller();
                return learn(input, mac);
            case "import": return importRecent(input);
            case "remove": return remove(mac);
            default: return error("未知操作");
        }
    }

    private Bundle importRecent(Bundle input) {
        ArrayList<Bundle> rows = input.getParcelableArrayList(EXTRA_RESERVATIONS);
        if (rows == null || rows.size() > 254) return error("设备档案格式错误");
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            purgeExpiredAutomaticLeases();
            db.execSQL("CREATE TABLE IF NOT EXISTS migration (name TEXT PRIMARY KEY)");
            ContentValues marker = new ContentValues();
            marker.put("name", "recent");
            boolean first = db.insertWithOnConflict("migration", null, marker, SQLiteDatabase.CONFLICT_IGNORE) != -1;
            long now = System.currentTimeMillis();
            int count = 0;
            // HotspotGate sends online clients first, then profiles ordered by last sighting.
            for (Bundle row : rows) {
                if (!first) break;
                String mac = normalizeMac(row.getString(EXTRA_MAC));
                String ip = row.getString(EXTRA_IP);
                long seen = row.getLong(EXTRA_LAST_SEEN);
                if (mac == null || !isUsableIp(ip) || seen < now - AUTO_RETENTION_MS
                        || seen > now || occupiedByOther(ip, mac)) continue;
                ContentValues values = new ContentValues();
                values.put("mac", mac);
                values.put("ip", ip);
                values.put("manual", 0);
                values.put("first_seen", seen);
                values.put("last_seen", seen);
                if (db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1) count++;
            }
            if (!first || count > 0) db.setTransactionSuccessful();
            Bundle result = new Bundle();
            result.putBoolean("ok", true);
            result.putInt("imported", count);
            result.putBoolean("complete", !first || count > 0);
            return result;
        } finally {
            db.endTransaction();
        }
    }

    private boolean occupiedByOther(String ip, String mac) {
        return attached() && occupants.containsKey(ip)
                && !mac.equals(occupants.get(ip));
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

    private Bundle reserve(Bundle input, String mac) {
        String ip = input.getString(EXTRA_IP, "").trim();
        if (mac == null || !isUsableIp(ip)) return error("MAC 或 IPv4 地址无效");
        if (occupiedByOther(ip, mac)) return error("该地址已有其他设备的有效租约");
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

    private Bundle learn(Bundle input, String mac) {
        String ip = input.getString(EXTRA_IP, "").trim();
        if (mac == null || !isUsableIp(ip)) return error("MAC 或 IPv4 地址无效");
        long now = System.currentTimeMillis();
        String hostname = input.getString(EXTRA_HOSTNAME, "");
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            purgeExpiredAutomaticLeases();
            Bundle existing = lookupInTransaction(db, mac);
            if (existing != null) {
                ContentValues update = new ContentValues();
                update.put("last_seen", now);
                if (!hostname.isEmpty()) update.put("hostname", hostname);
                db.update(TABLE, update, "mac = ?", new String[]{mac});
                db.setTransactionSuccessful();
                existing.putBoolean("ok", true);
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
            purgeExpiredAutomaticLeases();
            try (Cursor conflict = db.query(TABLE, new String[]{"mac"}, "ip = ? AND mac != ?",
                    new String[]{ip, mac}, null, null, null)) {
                if (conflict.moveToFirst()) return error("这个地址已经被另一台设备保留");
            }
            Bundle current = lookupInTransaction(db, mac);
            if (current != null) {
                values.put("first_seen", current.getLong(EXTRA_FIRST_SEEN));
                if (values.getAsString("hostname").isEmpty()) values.put("hostname", current.getString(EXTRA_HOSTNAME));
            }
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
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        result.putBoolean("hookStarted", attached());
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
        if (uid == Process.myUid()) return true;
        PackageManager pm = providerContext().getPackageManager();
        if (pm.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) return false;
        String[] packages = pm.getPackagesForUid(uid);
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
        if (!MAC.matcher(mac).matches() || "00:00:00:00:00:00".equals(mac)) return null;
        return (Integer.parseInt(mac.substring(0, 2), 16) & 1) == 0 ? mac : null;
    }

    static boolean isUsableIp(String value) {
        if (value == null || !value.matches("192[.]168[.]77[.][1-9][0-9]{0,2}")) return false;
        int host = Integer.parseInt(value.substring(value.lastIndexOf('.') + 1));
        return host <= 254 && host != 1;
    }

    private static Bundle error(String message) {
        Bundle result = new Bundle();
        result.putBoolean("ok", false);
        result.putString("error", message);
        return result;
    }

    private static final class Database extends SQLiteOpenHelper {
        Database(Context context) {
            super(context, "chopin-dhcp.db", null, 2);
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
            if (oldVersion < 2) {
                db.execSQL("UPDATE leases SET ip = CASE WHEN substr(ip, 13) = '1' "
                        + "THEN '192.168.77.95' ELSE '192.168.77.' || substr(ip, 13) END "
                        + "WHERE ip LIKE '192.168.104.%'");
            }
        }
    }
}
