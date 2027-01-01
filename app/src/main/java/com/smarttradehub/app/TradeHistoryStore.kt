package com.smarttradehub.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class TradeHistoryStore(context: Context) {
    private val dbHelper = TradeHistoryDb(context.applicationContext)

    fun insert(record: TradeRecord): Long {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("asset", record.assetId)
            put("asset_label", record.assetLabel.ifBlank { Asset.byId(record.assetId).label })
            put("source", record.source)
            put("direction", record.direction)
            put("entry", record.entry)
            put("stop_loss", record.stopLoss)
            put("take_profit", record.takeProfit)
            put("confidence", record.confidence)
            put("rsi", record.rsi)
            put("note", record.notes)
            put("created_at", record.timestamp)
        }
        val id = db.insert("trades", null, values)
        db.close()
        return id
    }

    fun query(assetId: String? = null, source: String? = null, direction: String? = null): List<TradeRecord> {
        val db = dbHelper.readableDatabase
        val whereParts = ArrayList<String>()
        val args = ArrayList<String>()
        if (!assetId.isNullOrBlank() && assetId != "ALL") {
            whereParts.add("asset = ?")
            args.add(assetId)
        }
        if (!source.isNullOrBlank() && source != "ALL") {
            whereParts.add("source = ?")
            args.add(source)
        }
        if (!direction.isNullOrBlank() && direction != "ALL") {
            whereParts.add("direction = ?")
            args.add(direction)
        }
        val where = if (whereParts.isEmpty()) null else whereParts.joinToString(" AND ")
        val cursor = db.query(
            "trades", null, where,
            if (args.isEmpty()) null else args.toTypedArray(),
            null, null, "created_at DESC", "300"
        )
        val list = ArrayList<TradeRecord>()
        while (cursor.moveToNext()) {
            val assetId = cursor.getString(cursor.getColumnIndexOrThrow("asset"))
            val storedLabel = cursor.getString(cursor.getColumnIndexOrThrow("asset_label")) ?: ""
            list.add(
                TradeRecord(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                    assetId = assetId,
                    assetLabel = storedLabel.ifBlank { Asset.byId(assetId).label },
                    source = cursor.getString(cursor.getColumnIndexOrThrow("source")),
                    direction = cursor.getString(cursor.getColumnIndexOrThrow("direction")),
                    entry = cursor.getDouble(cursor.getColumnIndexOrThrow("entry")),
                    stopLoss = cursor.getDouble(cursor.getColumnIndexOrThrow("stop_loss")),
                    takeProfit = cursor.getDouble(cursor.getColumnIndexOrThrow("take_profit")),
                    confidence = cursor.getDouble(cursor.getColumnIndexOrThrow("confidence")),
                    rsi = cursor.getDouble(cursor.getColumnIndexOrThrow("rsi")),
                    notes = cursor.getString(cursor.getColumnIndexOrThrow("note")),
                    timestamp = cursor.getLong(cursor.getColumnIndexOrThrow("created_at"))
                )
            )
        }
        cursor.close()
        db.close()
        return list
    }

    fun clearAll() {
        val db = dbHelper.writableDatabase
        db.execSQL("DELETE FROM trades")
        db.close()
    }

    fun deleteById(id: Long) {
        val db = dbHelper.writableDatabase
        db.delete("trades", "id = ?", arrayOf(id.toString()))
        db.close()
    }
}

class TradeHistoryDb(context: Context) : SQLiteOpenHelper(context, "trade_history.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE trades (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "asset TEXT NOT NULL," +
                "asset_label TEXT NOT NULL DEFAULT ''," +
                "source TEXT NOT NULL," +
                "direction TEXT NOT NULL," +
                "entry REAL NOT NULL," +
                "stop_loss REAL NOT NULL," +
                "take_profit REAL NOT NULL," +
                "confidence REAL NOT NULL," +
                "rsi REAL NOT NULL DEFAULT 0," +
                "note TEXT NOT NULL," +
                "created_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE trades ADD COLUMN asset_label TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE trades ADD COLUMN rsi REAL NOT NULL DEFAULT 0")
        }
    }
}
