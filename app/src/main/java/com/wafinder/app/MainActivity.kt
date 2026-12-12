package com.wafinder.app

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.widget.Toast
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF075E54)
private val Accent = Color(0xFF25D366)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, secondary = Accent)) { App() }
        }
    }
}

private fun fmt(t: Long) = if (t <= 0) "" else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(t))

private fun open(ctx: android.content.Context, i: Item) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(i.uri, i.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) { Toast.makeText(ctx, "لا يوجد تطبيق لفتح الملف", Toast.LENGTH_SHORT).show() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: Vm = viewModel()) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::setTree) }
    val initial = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Android/media")
    val loader = remember { ImageLoader.Builder(ctx).components { add(VideoFrameDecoder.Factory()) }.build() }
    var tab by remember { mutableStateOf(Cat.IMAGES) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("WA Finder") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Green, titleContentColor = Color.White, actionIconContentColor = Color.White),
            actions = {
                if (vm.tree != null) {
                    TextButton(onClick = { vm.scan() }) { Text("تحديث", color = Color.White) }
                    TextButton(onClick = { picker.launch(initial) }) { Text("تغيير المجلد", color = Color.White) }
                }
            })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (vm.tree == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("اختر مجلد واتساب", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))
                    Text("سيفتح مجلد Android/media. ادخل إلى com.whatsapp (أو com.whatsapp.w4b) واضغط \"استخدام هذا المجلد\". التطبيق يقرأ فقط ولا يرسل أي بيانات.")
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = { picker.launch(initial) }) { Text("فتح مجلد Android") }
                }
            } else {
                if (vm.scanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("جاري الفحص... ${vm.count} ملف", Modifier.padding(8.dp))
                }
                ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                    Cat.values().forEach { c ->
                        val n = vm.items.count { it.cat == c }
                        Tab(selected = tab == c, onClick = { tab = c }, text = { Text("${c.label} ($n)") })
                    }
                }
                val list = vm.items.filter { it.cat == tab }
                when (tab) {
                    Cat.IMAGES, Cat.VIDEOS -> MediaGrid(list, loader, tab == Cat.VIDEOS)
                    Cat.MESSAGES -> Messages(vm, list)
                    else -> FileList(list)
                }
            }
        }
    }
}

@Composable
fun MediaGrid(list: List<Item>, loader: ImageLoader, video: Boolean) {
    val ctx = LocalContext.current
    if (list.isEmpty()) { Empty(); return }
    LazyVerticalGrid(GridCells.Adaptive(110.dp), contentPadding = PaddingValues(4.dp)) {
        gridItems(list, key = { it.uri.toString() }) { i ->
            Box(Modifier.padding(2.dp).aspectRatio(1f).clip(MaterialTheme.shapes.small).background(Color.LightGray).clickable { open(ctx, i) }) {
                AsyncImage(model = i.uri, imageLoader = loader, contentDescription = i.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (video) Text("▶", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
fun FileList(list: List<Item>) {
    val ctx = LocalContext.current
    if (list.isEmpty()) { Empty(); return }
    LazyColumn {
        items(list, key = { it.uri.toString() }) { i ->
            ListItem(
                headlineContent = { Text(i.name, maxLines = 1) },
                supportingContent = { Text("${Formatter.formatShortFileSize(ctx, i.size)} • ${fmt(i.modified)}") },
                modifier = Modifier.clickable { open(ctx, i) })
            HorizontalDivider()
        }
    }
}

@Composable
fun Empty() = Box(Modifier.fillMaxSize(), Alignment.Center) { Text("لا توجد ملفات") }

@Composable
fun Messages(vm: Vm, files: List<Item>) {
    var key by rememberSaveable { mutableStateOf("") }
    var q by rememberSaveable { mutableStateOf("") }
    val backups = files.filter { it.isBackup }
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("مفتاح التشفير (64 خانة)") },
                supportingText = { Text("${key.count { !it.isWhitespace() }}/64") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), maxLines = 3)
            Text("النسخ الاحتياطية المشفرة (crypt15):", style = MaterialTheme.typography.titleSmall)
            if (backups.isEmpty()) Text("لم يتم العثور على نسخ مشفرة. تأكد من اختيار المجلد الصحيح.")
        }
        items(backups, key = { it.uri.toString() }) { b ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.name, maxLines = 1)
                        Text("${Formatter.formatShortFileSize(ctx, b.size)} • ${fmt(b.modified)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { vm.decrypt(b, key) }, enabled = !vm.busy) { Text("فك التشفير") }
                }
            }
        }
        item {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (vm.status.isNotEmpty()) Text(vm.status)
            if (vm.messages.isNotEmpty()) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text("بحث في الرسائل") }, singleLine = true)
        }
        val shown = if (q.isBlank()) vm.messages else vm.messages.filter { it.text.contains(q, true) || it.chat.contains(q, true) }
        items(shown.take(1000)) { m ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (m.fromMe) Color(0xFFDCF8C6) else Color(0xFFF1F1F1))) {
                Column(Modifier.padding(10.dp)) {
                    Text(m.chat.substringBefore('@') + " • " + fmt(m.time), style = MaterialTheme.typography.labelSmall)
                    Text(m.text)
                }
            }
        }
    }
}
