package com.wafinder.app

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as DC

object Scanner {
    private val img = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")
    private val vid = setOf("mp4", "3gp", "mkv", "mov", "avi", "webm")
    private val aud = setOf("mp3", "m4a", "aac", "amr", "ogg", "wav", "opus")

    fun classify(name: String, path: String): Cat {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            name.contains(".crypt", true) || ext == "db" -> Cat.MESSAGES
            ext in img -> Cat.IMAGES
            ext in vid -> Cat.VIDEOS
            ext == "opus" || path.contains("Voice Notes", true) -> Cat.VOICE
            ext in aud -> Cat.AUDIO
            else -> Cat.DOCS
        }
    }

    fun scan(ctx: Context, tree: Uri, onProgress: (Int) -> Unit): List<Item> {
        val out = ArrayList<Item>()
        val cols = arrayOf(
            DC.Document.COLUMN_DOCUMENT_ID, DC.Document.COLUMN_DISPLAY_NAME,
            DC.Document.COLUMN_MIME_TYPE, DC.Document.COLUMN_SIZE, DC.Document.COLUMN_LAST_MODIFIED
        )
        fun walk(docId: String, parent: String, path: String) {
            val children = DC.buildChildDocumentsUriUsingTree(tree, docId)
            val c = try { ctx.contentResolver.query(children, cols, null, null, null) } catch (e: Exception) { null } ?: return
            c.use {
                while (it.moveToNext()) {
                    val id = it.getString(0)
                    val name = it.getString(1) ?: continue
                    val mime = it.getString(2) ?: "*/*"
                    if (mime == DC.Document.MIME_TYPE_DIR) {
                        if (parent.equals("media", true) && !name.contains("whatsapp", true)) continue
                        if (name == "data" || name == "obb") continue
                        walk(id, name, "$path/$name")
                    } else {
                        if (name == ".nomedia") continue
                        out.add(Item(
                            DC.buildDocumentUriUsingTree(tree, id), name, mime,
                            it.getLong(3), it.getLong(4), classify(name, path), path
                        ))
                        if (out.size % 50 == 0) onProgress(out.size)
                    }
                }
            }
        }
        walk(DC.getTreeDocumentId(tree), "", "")
        onProgress(out.size)
        return out.sortedByDescending { it.modified }
    }
}
