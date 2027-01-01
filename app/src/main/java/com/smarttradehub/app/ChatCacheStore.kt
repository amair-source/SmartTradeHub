package com.smarttradehub.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatCacheStore(context: Context) : SQLiteOpenHelper(context, "ai_cache.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE cache (key TEXT PRIMARY KEY, response TEXT, timestamp INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    fun get(key: String): String? {
        readableDatabase.rawQuery("SELECT response FROM cache WHERE key = ? AND timestamp > ?", 
            arrayOf(key, (System.currentTimeMillis() - 3600000).toString())).use {
            if (it.moveToFirst()) return it.getString(0)
        }
        return null
    }

    fun put(key: String, response: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("response", response)
            put("timestamp", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
}
