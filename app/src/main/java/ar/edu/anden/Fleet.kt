package ar.edu.anden

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET

data class Robot(val id: String, val sector: String, val battery: Int)

/** La ronda recibida de la API no cumple las reglas del registro y se rechaza completa. */
class InvalidRoundException(val reason: String) : Exception(reason)

interface FleetApi {
    @GET("fleet") suspend fun read(): List<Robot>
}

class FleetStore(context: Context) : SQLiteOpenHelper(context, "anden.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE fleet(id TEXT PRIMARY KEY, sector TEXT NOT NULL, battery INTEGER NOT NULL)")
        db.execSQL("INSERT INTO fleet VALUES ('DEMO-01','Taller (muestra)',68)")
        db.execSQL(CREATE_INSPECTED)
    }

    // Migración 1 -> 2: agrega la tabla de revisadas sin tocar los datos de la flota.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL(CREATE_INSPECTED)
    }

    fun read(): List<Robot> = readableDatabase.rawQuery(
        "SELECT id,sector,battery FROM fleet ORDER BY id", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(Robot(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
        }
    }

    /** Reemplaza solo la tabla fleet. La tabla inspected no se toca. */
    fun replace(rows: List<Robot>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("fleet", null, null)
            rows.forEach { robot ->
                val values = ContentValues().apply {
                    put("id", robot.id)
                    put("sector", robot.sector)
                    put("battery", robot.battery)
                }
                db.insertOrThrow("fleet", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun readInspected(): Set<String> = readableDatabase.rawQuery(
        "SELECT id FROM inspected", null
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    /** Idempotente: marcar dos veces el mismo id deja una sola fila. */
    fun markInspected(id: String) {
        writableDatabase.execSQL("INSERT OR IGNORE INTO inspected(id) VALUES (?)", arrayOf<Any>(id))
    }

    private companion object {
        const val CREATE_INSPECTED = "CREATE TABLE IF NOT EXISTS inspected(id TEXT PRIMARY KEY)"
    }
}

class FleetRepository(context: Context) {
    private val store = FleetStore(context)
    private val api = Retrofit.Builder().baseUrl("http://localhost:8765/")
        .addConverterFactory(GsonConverterFactory.create()).build().create(FleetApi::class.java)

    fun local() = store.read()
    fun inspected() = store.readInspected()
    fun markInspected(id: String) = store.markInspected(id)

    suspend fun refresh(): List<Robot> {
        val round = api.read()
        validate(round)          // antes de escribir: una ronda inválida no toca SQLite
        store.replace(round)     // una ronda vacía válida se acepta
        return local()
    }

    private fun validate(round: List<Robot>) {
        val invalid = round.firstOrNull { it.battery !in 0..100 }
        if (invalid != null) {
            throw InvalidRoundException("${invalid.id} informa batería ${invalid.battery}% (fuera de 0..100)")
        }
    }

    fun close() = store.close()
}
