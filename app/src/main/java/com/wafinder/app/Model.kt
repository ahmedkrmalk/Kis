package com.wafinder.app

import android.net.Uri

enum class Cat(val label: String) {
    IMAGES("الصور"), VIDEOS("الفيديو"), AUDIO("الصوتيات"),
    VOICE("الرسائل الصوتية"), DOCS("المستندات"), MESSAGES("الرسائل")
}

data class Item(
    val uri: Uri, val name: String, val mime: String,
    val size: Long, val modified: Long, val cat: Cat, val path: String
) {
    val isBackup get() = name.contains(".crypt", true)
}

data class Msg(val chat: String, val fromMe: Boolean, val time: Long, val text: String)
