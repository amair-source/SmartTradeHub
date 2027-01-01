package com.smarttradehub.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class ChatSession(val id: Long, val title: String, val timestamp: Long)
data class ChatMessagePersistent(val id: Int = 0, val sessionId: Long, val role: String, val text: String, val providerLabel: String, val timestamp: Long)

class ChatHistoryStore(context: Context) : SQLiteOpenHelper(context, "chat_sessions.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, timestamp INTEGER)")
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, sessionId INTEGER, role TEXT, text TEXT, provider TEXT, timestamp INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS sessions (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, timestamp INTEGER)")
            db.execSQL("CREATE TABLE IF NOT EXISTS messages (id INTEGER PRIMARY KEY AUTOINCREMENT, sessionId INTEGER, role TEXT, text TEXT, provider TEXT, timestamp INTEGER)")
        }
    }

    fun createSession(title: String): Long {
        return writableDatabase.insert("sessions", null, ContentValues().apply {
            put("title", title); put("timestamp", System.currentTimeMillis())
        })
    }

    fun getSessions(): List<ChatSession> {
        val list = mutableListOf<ChatSession>()
        readableDatabase.rawQuery("SELECT * FROM sessions ORDER BY timestamp DESC", null).use { c ->
            while (c.moveToNext()) list.add(ChatSession(c.getLong(0), c.getString(1), c.getLong(2)))
        }
        return list
    }

    fun insert(msg: ChatMessagePersistent) {
        writableDatabase.insert("messages", null, ContentValues().apply {
            put("sessionId", msg.sessionId); put("role", msg.role); put("text", msg.text)
            put("provider", msg.providerLabel); put("timestamp", msg.timestamp)
        })
    }

    fun getMessages(sessionId: Long): List<ChatMessagePersistent> {
        val list = mutableListOf<ChatMessagePersistent>()
        readableDatabase.rawQuery("SELECT * FROM messages WHERE sessionId = ? ORDER BY timestamp ASC, id ASC", arrayOf(sessionId.toString())).use { c ->
            while (c.moveToNext()) list.add(ChatMessagePersistent(c.getInt(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
        }
        return list
    }

    fun deleteSession(sessionId: Long) {
        val db = writableDatabase
        db.delete("messages", "sessionId = ?", arrayOf(sessionId.toString()))
        db.delete("sessions", "id = ?", arrayOf(sessionId.toString()))
    }
}
