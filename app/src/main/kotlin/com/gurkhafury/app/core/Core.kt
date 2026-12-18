package com.gurkhafury.app.core

import java.util.TimeZone

/** Kotlin face of the C++ core (libgfcore.so). All text crosses JNI as UTF-8 bytes. */
object Core {
  const val DAY_START = 1
  const val CLUSTER_FIRST = 2
  const val CLUSTER_LAST = 4

  init { System.loadLibrary("gfcore") }

  private external fun estimateTokens(text: ByteArray): Int
  private external fun extractEmails(text: ByteArray): ByteArray
  private external fun fuzzyRank(query: ByteArray, items: Array<ByteArray>, limit: Int): IntArray
  private external fun chatLayout(ts: LongArray, senders: LongArray, tzOffsetSec: Int, gapSec: Int): ByteArray
  private external fun radarPoints(values: FloatArray, maxVal: Float, cx: Float, cy: Float, r: Float): FloatArray
  private external fun csvBuild(cells: Array<ByteArray>, cols: Int): ByteArray
  private external fun formatUid(uid: ByteArray): ByteArray

  private fun b(s: String) = s.toByteArray(Charsets.UTF_8)
  private fun s(a: ByteArray) = String(a, Charsets.UTF_8)

  /** Approximate tokens (for the Agent token meter, not billing). */
  fun tokens(text: String): Int = estimateTokens(b(text))

  /** Unique lower-case email addresses in free text. */
  fun emails(text: String): List<String> = s(extractEmails(b(text))).let { if (it.isEmpty()) emptyList() else it.split('\n') }

  /** Indices of [items] matching [query], best first. */
  fun fuzzy(query: String, items: List<String>, limit: Int = 50): List<Int> =
    fuzzyRank(b(query), Array(items.size) { b(items[it]) }, limit).toList()

  /** Flags per message (oldest first): DAY_START, CLUSTER_FIRST, CLUSTER_LAST. */
  fun layout(timestampsMs: LongArray, senderKeys: LongArray, gapSec: Int = 300, tzOffsetSec: Int = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000): ByteArray =
    chatLayout(timestampsMs, senderKeys, tzOffsetSec, gapSec)

  /** Radar polygon vertices as x0,y0,x1,y1,... */
  fun radar(values: FloatArray, maxVal: Float, cx: Float, cy: Float, r: Float): FloatArray = radarPoints(values, maxVal, cx, cy, r)

  /** CSV text (with BOM) from row-major [cells]. */
  fun csv(cells: List<String>, cols: Int): String = s(csvBuild(Array(cells.size) { b(cells[it]) }, cols))

  fun uid(uid: String): String = s(formatUid(b(uid)))
}
