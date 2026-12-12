package com.wafinder.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class Vm(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("p", 0)
    var tree by mutableStateOf<Uri?>(prefs.getString("tree", null)?.let(Uri::parse))
    var items by mutableStateOf<List<Item>>(emptyList())
    var scanning by mutableStateOf(false)
    var count by mutableStateOf(0)
    var messages by mutableStateOf<List<Msg>>(emptyList())
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    init { if (tree != null) scan() }

    fun setTree(uri: Uri) {
        getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        prefs.edit().putString("tree", uri.toString()).apply()
        tree = uri
        scan()
    }

    fun scan() {
        val t = tree ?: return
        scanning = true; count = 0
        viewModelScope.launch(Dispatchers.IO) {
            val r = try { Scanner.scan(getApplication(), t) { count = it } } catch (e: Exception) { emptyList() }
            items = r; scanning = false
        }
    }

    fun decrypt(item: Item, keyRaw: String) {
        val key = keyRaw.filter { !it.isWhitespace() }
        if (!Regex("[0-9a-fA-F]{64}").matches(key)) { status = "المفتاح لازم يكون 64 رقم/حرف هيكسا"; return }
        busy = true; status = "جاري فك التشفير..."; messages = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            val tmp = File(getApplication<Application>().cacheDir, "msgstore.db")
            try {
                val bytes = getApplication<Application>().contentResolver.openInputStream(item.uri)!!.use { it.readBytes() }
                Crypt15.decryptToSqlite(bytes, key, tmp)
                val m = Crypt15.readMessages(tmp)
                messages = m
                status = if (m.isEmpty()) "تم فك التشفير لكن لا توجد رسائل نصية" else "تم: ${m.size} رسالة"
            } catch (e: WrongKeyException) {
                status = "المفتاح غير صحيح"
            } catch (e: Throwable) {
                status = "فشل: ${e.message ?: e.javaClass.simpleName}"
            } finally { tmp.delete(); busy = false }
        }
    }
}
