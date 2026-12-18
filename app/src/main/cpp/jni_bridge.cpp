// Thin JNI layer: Kotlin passes UTF-8 as ByteArray (never Java "modified UTF-8"), so emoji and Nepali text stay intact.
#include <jni.h>

#include <string>
#include <vector>

#include "core.hpp"

namespace {
std::string str(JNIEnv* env, jbyteArray a) {
  if (!a) return {};
  jsize n = env->GetArrayLength(a);
  std::string s(static_cast<size_t>(n), '\0');
  if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(&s[0]));
  return s;
}
jbyteArray bytes(JNIEnv* env, const std::string& s) {
  jbyteArray a = env->NewByteArray(static_cast<jsize>(s.size()));
  if (a && !s.empty()) env->SetByteArrayRegion(a, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte*>(s.data()));
  return a;
}
std::vector<std::string> strs(JNIEnv* env, jobjectArray arr) {
  std::vector<std::string> v;
  if (!arr) return v;
  jsize n = env->GetArrayLength(arr);
  v.reserve(static_cast<size_t>(n));
  for (jsize i = 0; i < n; ++i) {
    jbyteArray e = static_cast<jbyteArray>(env->GetObjectArrayElement(arr, i));
    v.push_back(str(env, e));
    env->DeleteLocalRef(e);
  }
  return v;
}
std::vector<std::string_view> views(const std::vector<std::string>& v) { return {v.begin(), v.end()}; }
}  // namespace

extern "C" {

JNIEXPORT jint JNICALL Java_com_gurkhafury_app_core_Core_estimateTokens(JNIEnv* env, jobject, jbyteArray text) {
  return gf::estimate_tokens(str(env, text));
}

JNIEXPORT jbyteArray JNICALL Java_com_gurkhafury_app_core_Core_extractEmails(JNIEnv* env, jobject, jbyteArray text) {
  std::string out;
  for (auto& e : gf::extract_emails(str(env, text))) { if (!out.empty()) out += '\n'; out += e; }
  return bytes(env, out);
}

JNIEXPORT jintArray JNICALL Java_com_gurkhafury_app_core_Core_fuzzyRank(JNIEnv* env, jobject, jbyteArray query, jobjectArray items, jint limit) {
  auto store = strs(env, items);
  auto r = gf::fuzzy_rank(str(env, query), views(store), limit < 0 ? 0 : static_cast<size_t>(limit));
  jintArray out = env->NewIntArray(static_cast<jsize>(r.size()));
  if (out && !r.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(r.size()), reinterpret_cast<const jint*>(r.data()));
  return out;
}

JNIEXPORT jbyteArray JNICALL Java_com_gurkhafury_app_core_Core_chatLayout(JNIEnv* env, jobject, jlongArray ts, jlongArray senders, jint tzOffsetSec, jint gapSec) {
  jsize n = env->GetArrayLength(ts);
  if (env->GetArrayLength(senders) != n) return env->NewByteArray(0);
  std::vector<int64_t> t(static_cast<size_t>(n)), s(static_cast<size_t>(n));
  if (n > 0) {
    env->GetLongArrayRegion(ts, 0, n, reinterpret_cast<jlong*>(t.data()));
    env->GetLongArrayRegion(senders, 0, n, reinterpret_cast<jlong*>(s.data()));
  }
  auto f = gf::chat_layout(t.data(), s.data(), t.size(), tzOffsetSec, gapSec);
  jbyteArray out = env->NewByteArray(n);
  if (out && n > 0) env->SetByteArrayRegion(out, 0, n, reinterpret_cast<const jbyte*>(f.data()));
  return out;
}

JNIEXPORT jfloatArray JNICALL Java_com_gurkhafury_app_core_Core_radarPoints(JNIEnv* env, jobject, jfloatArray values, jfloat maxVal, jfloat cx, jfloat cy, jfloat r) {
  jsize n = env->GetArrayLength(values);
  std::vector<float> v(static_cast<size_t>(n));
  if (n > 0) env->GetFloatArrayRegion(values, 0, n, v.data());
  auto p = gf::radar_points(v.data(), v.size(), maxVal, cx, cy, r);
  jfloatArray out = env->NewFloatArray(static_cast<jsize>(p.size()));
  if (out && !p.empty()) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(p.size()), p.data());
  return out;
}

JNIEXPORT jbyteArray JNICALL Java_com_gurkhafury_app_core_Core_csvBuild(JNIEnv* env, jobject, jobjectArray cells, jint cols) {
  auto store = strs(env, cells);
  return bytes(env, gf::csv_build(views(store), cols < 0 ? 0 : static_cast<size_t>(cols)));
}

JNIEXPORT jbyteArray JNICALL Java_com_gurkhafury_app_core_Core_formatUid(JNIEnv* env, jobject, jbyteArray uid) {
  return bytes(env, gf::format_uid(str(env, uid)));
}

}  // extern "C"
