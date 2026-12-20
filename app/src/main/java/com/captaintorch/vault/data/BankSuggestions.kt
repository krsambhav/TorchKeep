package com.captaintorch.vault.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** Only an issuer hint. Never use this to validate a card or determine its network. */
object BankSuggestions {
    private val index = IssuerIndex()

    suspend fun lookup(context: Context, prefix: String): String? = withContext(Dispatchers.IO) {
        index.lookup(prefix) { path ->
            context.assets.open(path).bufferedReader().use { it.readText() }
        }
    }
}

/** Only Indian-issued prefixes are bundled. Other cards keep manual bank entry. */
internal class IssuerIndex {
    private class Table(val prefixes: IntArray, val banks: Array<String>)

    private fun parse(data: JSONObject): Table {
        val names = data.getJSONArray("names")
        val keys = data.getJSONArray("prefixes")
        val ids = data.getJSONArray("index")
        val prefixes = IntArray(keys.length()) { keys.getInt(it) }
        val banks = Array(prefixes.size) { names.getString(ids.getInt(it)) }
        return Table(prefixes, banks)
    }

    private var cached: Table? = null

    @Synchronized
    fun lookup(prefix: String, read: (String) -> String): String? {
        if (prefix.length != 6 || !prefix.all { it in '0'..'9' }) return null
        val table = cached ?: try {
            parse(JSONObject(read("issuers/in.json"))).also { cached = it }
        } catch (_: IOException) {
            return null
        } catch (_: JSONException) {
            return null
        }
        return table.banks.getOrNull(table.prefixes.binarySearch(prefix.toInt()))
    }
}
