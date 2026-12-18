package com.gurkhafury.app.ui.agent

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.core.Core
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.*
import com.gurkhafury.app.ui.common.*
import org.json.JSONArray
import org.json.JSONObject

/** Builds the report files. CSV text comes from the C++ core; the PDF uses Android's PdfDocument. */
object ReportExporter {
  private val HEAD = listOf("Player", "Games", "Scrims", "Attended", "No-shows", "Late", "Matches", "Avg rating", "Training done", "Training open", "Training missed")

  private fun rows(r: JSONObject): List<List<String>> = (r.optJSONArray("players")?.objects() ?: emptyList()).map { p ->
    listOf(p.optString("name"), (p.optJSONArray("games")?.strings() ?: emptyList()).joinToString("/"), p.optInt("scrims").toString(), p.optInt("attended").toString(), p.optInt("no_shows").toString(),
      p.optInt("late").toString(), p.optInt("matches").toString(), if (p.isNull("avg_rating")) "" else p.optDouble("avg_rating").toString(),
      p.optInt("training_done").toString(), p.optInt("training_open").toString(), p.optInt("training_missed").toString())
  }

  fun csv(r: JSONObject): ByteArray = Core.csv(HEAD + rows(r).flatten(), HEAD.size).toByteArray(Charsets.UTF_8)

  fun pdf(r: JSONObject, title: String): ByteArray {
    val doc = android.graphics.pdf.PdfDocument()
    val w = 595; val h = 842; val margin = 36f
    val head = android.graphics.Paint().apply { textSize = 18f; isFakeBoldText = true }
    val bold = android.graphics.Paint().apply { textSize = 9f; isFakeBoldText = true }
    val txt = android.graphics.Paint().apply { textSize = 9f }
    val small = android.graphics.Paint().apply { textSize = 8f; color = 0xFF666666.toInt() }
    val colX = floatArrayOf(36f, 150f, 200f, 245f, 290f, 335f, 370f, 415f, 455f, 495f, 530f)
    val short = listOf("Player", "Scrims", "Att.", "No-show", "Late", "Match", "Rating", "T done", "T open", "T miss")
    val data = rows(r)
    var page = 0; var y = 0f
    var pg: android.graphics.pdf.PdfDocument.Page? = null
    fun newPage() {
      pg?.let { doc.finishPage(it) }
      page++; pg = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(w, h, page).create()); y = margin + 14f
      val c = pg!!.canvas
      if (page == 1) { c.drawText(title, margin, y, head); y += 16f; c.drawText("${r.optString("from").take(10)} to ${r.optString("to").take(10)} · ${data.size} players · generated ${java.text.SimpleDateFormat("d MMM yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}", margin, y, small); y += 22f }
      // table header (name column uses the first two slots)
      short.forEachIndexed { i, t -> c.drawText(t, if (i == 0) colX[0] else colX[i + 1], y, bold) }
      y += 14f
    }
    newPage()
    data.forEach { row ->
      if (y > h - margin) newPage()
      val c = pg!!.canvas
      c.drawText(row[0].take(26), colX[0], y, txt)
      // columns: scrims, attended, no-shows, late, matches, rating, training done/open/missed
      listOf(row[2], row[3], row[4], row[5], row[6], row[7], row[8], row[9], row[10]).forEachIndexed { i, t -> c.drawText(t, colX[i + 2], y, txt) }
      y += 14f
    }
    pg?.let { doc.finishPage(it) }
    val out = java.io.ByteArrayOutputStream(); doc.writeTo(out); doc.close()
    return out.toByteArray()
  }

  /** Saves to the Downloads folder. Returns the file's content Uri (Android 10+) or null if saved to app storage. */
  fun save(ctx: android.content.Context, name: String, mime: String, bytes: ByteArray): android.net.Uri? {
    if (android.os.Build.VERSION.SDK_INT >= 29) {
      val v = android.content.ContentValues().apply { put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name); put(android.provider.MediaStore.Downloads.MIME_TYPE, mime); put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS) }
      val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw ApiError(0, "Could not create the file in Downloads.")
      ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
      return uri
    }
    java.io.File(ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS), name).writeBytes(bytes)
    return null
  }
}
