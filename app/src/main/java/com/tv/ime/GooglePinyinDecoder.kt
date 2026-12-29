package com.tv.ime

import android.content.Context
import java.io.File

/** AOSP offline decoder; no network or voice support. */
internal class GooglePinyinDecoder(context: Context) {
    data class Entry(val text: String, val consumed: Int, val id: Int)
    data class Result(val formatted: String, val entries: List<Entry>)
    private var ready = false
    private var lastInput = ""
    private var lastResult: Result? = null
    init {
        ready = runCatching {
            System.loadLibrary("tvime_pinyin")
            val dir = File(context.filesDir, "google-pinyin").apply { mkdirs() }
            val dict = File(dir, "dict-v1.dat")
            if (!dict.isFile || dict.length() != 1068442L) {
                val temp = File(dir, "dict-v1.tmp")
                context.assets.open("google_pinyin.dat").use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(temp.length() == 1068442L)
                check(temp.renameTo(dict))
            }
            nativeOpen(dict.absolutePath, File(dir, "user.dat").absolutePath)
        }.getOrDefault(false)
    }
    fun search(input: String): Result? {
        if (!ready || input.isEmpty()) return null
        if (lastInput == input) return lastResult
        lastInput = input
        lastResult = runCatching {
            val rows = nativeQuery(input, 128)
            if (rows.isEmpty()) null else {
                val entries = rows.drop(1).mapNotNull { row ->
                    val parts = row.split('\t', limit = 3)
                    val consumed = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                    val id = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                    val text = parts.getOrNull(2) ?: return@mapNotNull null
                    if (consumed !in 1..input.length || text.isEmpty()) null else Entry(text,consumed,id)
                }
                if (entries.isEmpty()) null else Result(rows[0],entries)
            }
        }.getOrNull()
        return lastResult
    }
    fun learn(input: String,text: String,consumed: Int) {
        if (!ready) return
        val entry = search(input)?.entries?.firstOrNull { it.text == text && it.consumed == consumed } ?: return
        runCatching { nativeLearn(input,entry.id,entry.text) }
        lastInput = ""
        lastResult = null
    }
    fun close() { if (ready) runCatching { nativeClose() }; ready = false }
    private external fun nativeOpen(system: String,user: String): Boolean
    private external fun nativeQuery(input: String,limit: Int): Array<String>
    private external fun nativeLearn(input: String,id: Int,text: String)
    private external fun nativeClose()
}
