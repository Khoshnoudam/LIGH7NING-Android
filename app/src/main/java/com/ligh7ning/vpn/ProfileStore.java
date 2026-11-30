package com.ligh7ning.vpn;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

final class ProfileStore extends SQLiteOpenHelper {
    record Profile(long id, String name, String link) {
        @Override public String toString() { return name; }
    }

    ProfileStore(Context context) { super(context, "profiles.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase database) {
        database.execSQL("CREATE TABLE profiles (id INTEGER PRIMARY KEY, name TEXT NOT NULL, link TEXT NOT NULL UNIQUE)");
    }

    @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        throw new IllegalStateException("No migration from version " + oldVersion);
    }

    long save(String link) {
        String normalized = link.trim();
        AetherProfile profile = AetherProfile.parse(normalized);
        ContentValues fields = new ContentValues();
        fields.put("name", profile.name());
        fields.put("link", normalized);
        long id = getWritableDatabase().insertWithOnConflict("profiles", null, fields, SQLiteDatabase.CONFLICT_IGNORE);
        if (id != -1) return id;
        try (Cursor result = getReadableDatabase().rawQuery("SELECT id FROM profiles WHERE link=?", new String[]{normalized})) {
            if (result.moveToFirst()) return result.getLong(0);
        }
        throw new IllegalStateException("Profile could not be saved");
    }

    Profile find(long id) {
        try (Cursor result = getReadableDatabase().rawQuery("SELECT id,name,link FROM profiles WHERE id=?",
                new String[]{Long.toString(id)})) {
            return result.moveToFirst() ? read(result) : null;
        }
    }

    List<Profile> list() {
        List<Profile> profiles = new ArrayList<>();
        try (Cursor result = getReadableDatabase().rawQuery("SELECT id,name,link FROM profiles ORDER BY id DESC", null)) {
            while (result.moveToNext()) profiles.add(read(result));
        }
        return profiles;
    }

    void delete(long id) {
        getWritableDatabase().delete("profiles", "id=?", new String[]{Long.toString(id)});
    }

    private static Profile read(Cursor result) {
        return new Profile(result.getLong(0), result.getString(1), result.getString(2));
    }
}
