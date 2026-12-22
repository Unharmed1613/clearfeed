package eu.clearfeed.app.ui

import android.database.sqlite.SQLiteException

/** False if the database could not take it, most likely because the storage is full. */
suspend fun tryWrite(write: suspend () -> Unit): Boolean = try { write(); true } catch (_: SQLiteException) { false }
