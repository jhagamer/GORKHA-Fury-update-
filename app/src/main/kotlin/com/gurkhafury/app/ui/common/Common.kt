package com.gurkhafury.app.ui.common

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
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun Avatar(path: String?, name: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
  val url = avatarUrl(path)
  Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
    if (url != null) AsyncImage(model = url, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    else Text(name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GfTopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
  TopAppBar(
    title = { Column { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis); if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) } },
    navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
    actions = actions,
    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
  )
}

@Composable fun Loading() { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }

@Composable
fun ErrorState(msg: String, onRetry: () -> Unit) {
  Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(msg, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    FilledTonalButton(onClick = onRetry) { Text("Try again") }
  }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String) {
  Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
  }
}

@Composable
fun RoleChip(role: String?) {
  if (role == null) return
  AssistChip(onClick = {}, label = { Text(role.replaceFirstChar { it.uppercase() }) }, colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.onSecondaryContainer, containerColor = MaterialTheme.colorScheme.secondaryContainer), border = null)
}

@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier) { Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp)) }

private val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
private val dayFmt = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
private val shortFmt = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault())
private val fullFmt = java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.getDefault())
private fun dayNumber(ms: Long): Long { val tz = java.util.TimeZone.getDefault(); return Math.floorDiv(ms + tz.getOffset(ms), 86_400_000L) }
fun fmtClock(ms: Long): String = clock.format(java.util.Date(ms))
fun fmtFull(ms: Long): String = fullFmt.format(java.util.Date(ms))
fun fmtDay(ms: Long): String { val d = dayNumber(ms) - dayNumber(System.currentTimeMillis()); return when (d) { 0L -> "Today"; -1L -> "Yesterday"; else -> dayFmt.format(java.util.Date(ms)) } }
fun fmtShort(ms: Long): String = if (ms == Long.MAX_VALUE) "" else if (dayNumber(ms) == dayNumber(System.currentTimeMillis())) clock.format(java.util.Date(ms)) else shortFmt.format(java.util.Date(ms))

/** One server query kept in state, reloaded on demand and whenever Realtime reports a change in [tables]. */
class Async<T>(private val scope: CoroutineScope, private val fetch: suspend () -> T) {
  var data by mutableStateOf<T?>(null); private set
  var error by mutableStateOf<String?>(null); private set
  var loading by mutableStateOf(true); private set
  fun reload() {
    scope.launch {
      try { data = fetch(); error = null }
      catch (e: ApiError) { error = e.message }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { error = "Something went wrong. Try again." }
      finally { loading = false }
    }
  }
}

@Composable
fun <T> rememberAsync(vm: AppViewModel, tables: Set<String> = emptySet(), key: Any? = null, fetch: suspend () -> T): Async<T> {
  val scope = rememberCoroutineScope()
  val a = remember(key) { Async(scope, fetch) }
  LaunchedEffect(a) {
    a.reload()
    if (tables.isNotEmpty()) vm.changes.collect { if (it in tables) { delay(250); a.reload() } }
  }
  return a
}

/** Runs [block]; shows API errors in the snackbar instead of crashing. */
fun guarded(scope: CoroutineScope, host: SnackbarHostState, block: suspend () -> Unit) {
  scope.launch {
    try { block() }
    catch (e: ApiError) { host.showSnackbar(e.message ?: "Something went wrong") }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { host.showSnackbar("Something went wrong. Try again.") }
  }
}

/** Reads a picked image. Photos are downscaled to 1600px JPEG; GIF/WebP keep their original bytes (animation). Returns bytes + mime, or null if too big. */
fun readPickedImage(ctx: android.content.Context, uri: android.net.Uri, maxBytes: Int = 8_000_000): Pair<ByteArray, String>? {
  val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
  val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
  if (mime == "image/gif" || mime == "image/webp" || mime == "image/png" && raw.size < 1_500_000) return if (raw.size <= maxBytes) raw to mime else null
  val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
  android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
  var sample = 1
  while (opts.outWidth / sample > 1600 || opts.outHeight / sample > 1600) sample *= 2
  val bmp = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
  val out = java.io.ByteArrayOutputStream()
  bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
  val bytes = out.toByteArray()
  return if (bytes.size <= maxBytes) bytes to "image/jpeg" else null
}

/** Stickers live on the device only (a personal library). They are uploaded to the chat when sent. */
object StickerStore {
  private fun dir(ctx: android.content.Context) = java.io.File(ctx.filesDir, "stickers").apply { mkdirs() }
  fun list(ctx: android.content.Context): List<java.io.File> = dir(ctx).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
  fun import(ctx: android.content.Context, uri: android.net.Uri): Boolean {
    val mime = ctx.contentResolver.getType(uri) ?: return false
    if (!mime.startsWith("image/")) return false
    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
    if (bytes.size > 1_000_000) return false
    val ext = if (mime == "image/gif") "gif" else if (mime == "image/png") "png" else "webp"
    java.io.File(dir(ctx), "s-${System.currentTimeMillis()}-${bytes.size}.$ext").writeBytes(bytes)
    return true
  }
  fun mime(f: java.io.File) = when (f.extension) { "gif" -> "image/gif"; "png" -> "image/png"; else -> "image/webp" }
}

/** Discord-style nameplate: the member's own uploaded image sits behind their name row. Text on it should be white. */
@Composable
fun Nameplate(path: String?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  val url = avatarUrl(path)
  Box(modifier.clip(RoundedCornerShape(14.dp))) {
    if (url != null) {
      AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
      Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.2f)))))
    }
    content()
  }
}

/** Image from the private chat bucket, loaded through a signed URL. */
@Composable
fun ChatThumb(repo: Repo, path: String, modifier: Modifier = Modifier) {
  val url by produceState<String?>(null, path) { value = try { repo.fileUrl("chat", path) } catch (_: Exception) { null } }
  if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
  else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
}
