package eu.clearfeed.app.ui

import android.database.sqlite.SQLiteException
import java.io.IOException

/** False if the database or the settings could not take it, most likely because the storage is full. */
suspend fun tryWrite(write: suspend () -> Unit): Boolean = try { write(); true } catch (_: SQLiteException) { false } catch (_: IOException) { false }
