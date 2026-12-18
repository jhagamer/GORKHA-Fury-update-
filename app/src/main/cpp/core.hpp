// Gurkha Fury core: pure C++17, no Android or JNI dependencies, so it can be unit-tested on any machine.
#pragma once
#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace gf {

// Rough token estimate for the Agent token meter (ASCII ~4 chars/token, other scripts ~0.7 token per character).
int estimate_tokens(std::string_view utf8);

// Unique, lower-cased email addresses found in free text (pasted lists, OCR output).
std::vector<std::string> extract_emails(std::string_view text, size_t max_n = 100);

// Subsequence fuzzy match. Returns -1 when `query` is not a subsequence of `text`, otherwise a score >= 1.
int fuzzy_score(std::string_view query, std::string_view text);
// Indices of `items` that match, best first (stable for ties). Empty query keeps the original order.
std::vector<int> fuzzy_rank(std::string_view query, const std::vector<std::string_view>& items, size_t limit);

// Per-message layout flags for a chat list (messages oldest to newest).
enum : uint8_t { kDayStart = 1, kClusterFirst = 2, kClusterLast = 4 };
std::vector<uint8_t> chat_layout(const int64_t* ts_ms, const int64_t* sender, size_t n, int tz_offset_sec, int cluster_gap_sec);

// Vertices of a radar (pentagon) polygon: value/max_val of radius r, first axis pointing up. out has 2*n floats.
std::vector<float> radar_points(const float* values, size_t n, float max_val, float cx, float cy, float r);

// RFC 4180 CSV with UTF-8 BOM (opens correctly in Excel). Cells starting with = + - @ are prefixed with ' unless numeric.
std::string csv_build(const std::vector<std::string_view>& cells, size_t cols);

// "0123456789012345" -> "0123 4567 8901 2345"; any other string is returned unchanged.
std::string format_uid(std::string_view uid);

}  // namespace gf
