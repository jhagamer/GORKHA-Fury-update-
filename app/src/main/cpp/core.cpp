#include "core.hpp"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdlib>

namespace gf {
namespace {
inline unsigned char lc(unsigned char c) { return static_cast<unsigned char>(std::tolower(c)); }
inline bool alnum(unsigned char c) { return std::isalnum(c) != 0; }
inline bool local_char(unsigned char c) { return alnum(c) || c == '.' || c == '_' || c == '%' || c == '+' || c == '-'; }
inline bool domain_char(unsigned char c) { return alnum(c) || c == '.' || c == '-'; }
inline int64_t floordiv(int64_t a, int64_t b) { int64_t q = a / b; return (a % b != 0 && ((a < 0) != (b < 0))) ? q - 1 : q; }

bool fully_numeric(const std::string& s) {
  if (s.empty()) return false;
  char* end = nullptr;
  std::strtod(s.c_str(), &end);
  return end && *end == '\0';
}
}  // namespace

int estimate_tokens(std::string_view s) {
  size_t ascii = 0, other = 0;
  for (unsigned char c : s) {
    if (c < 0x80) ++ascii;
    else if ((c & 0xC0) != 0x80) ++other;  // count lead bytes only: one per character
  }
  return static_cast<int>(std::ceil(ascii / 4.0 + other * 0.7));
}

std::vector<std::string> extract_emails(std::string_view s, size_t max_n) {
  std::vector<std::string> out;
  for (size_t i = 0; i < s.size() && out.size() < max_n; ++i) {
    if (s[i] != '@') continue;
    size_t a = i;
    while (a > 0 && local_char(static_cast<unsigned char>(s[a - 1]))) --a;
    size_t b = i + 1;
    while (b < s.size() && domain_char(static_cast<unsigned char>(s[b]))) ++b;
    while (b > i + 1 && (s[b - 1] == '.' || s[b - 1] == '-')) --b;
    std::string local(s.substr(a, i - a)), dom(s.substr(i + 1, b - i - 1));
    while (!local.empty() && (local[0] == '.' || local[0] == '-' || local[0] == '+' || local[0] == '%')) local.erase(0, 1);
    size_t dot = dom.rfind('.');
    if (local.empty() || dom.empty() || dot == std::string::npos || dot == 0 || dom.size() - dot - 1 < 2) continue;
    bool tld_ok = true;
    for (size_t k = dot + 1; k < dom.size(); ++k) tld_ok = tld_ok && std::isalpha(static_cast<unsigned char>(dom[k]));
    if (!tld_ok || dom.find("..") != std::string::npos) continue;
    std::string email = local + "@" + dom;
    std::transform(email.begin(), email.end(), email.begin(), [](unsigned char c) { return static_cast<char>(lc(c)); });
    if (std::find(out.begin(), out.end(), email) == out.end()) out.push_back(std::move(email));
  }
  return out;
}

int fuzzy_score(std::string_view q, std::string_view t) {
  if (q.empty()) return 1;
  int score = 0;
  long last = -2;
  size_t qi = 0;
  for (size_t i = 0; i < t.size() && qi < q.size(); ++i) {
    if (lc(static_cast<unsigned char>(t[i])) != lc(static_cast<unsigned char>(q[qi]))) continue;
    int s = 10;
    if (i == 0) s += 15;
    else if (!alnum(static_cast<unsigned char>(t[i - 1]))) s += 8;
    if (static_cast<long>(i) == last + 1) s += 12;
    else if (last >= 0) s -= static_cast<int>(std::min<long>(static_cast<long>(i) - last - 1, 6));
    score += s;
    last = static_cast<long>(i);
    ++qi;
  }
  if (qi < q.size()) return -1;
  return std::max(1, score * 8 - static_cast<int>(std::min<size_t>(t.size(), 200)) / 2);
}

std::vector<int> fuzzy_rank(std::string_view q, const std::vector<std::string_view>& items, size_t limit) {
  std::vector<std::pair<int, int>> hit;  // (score, index)
  for (size_t i = 0; i < items.size(); ++i) {
    int s = fuzzy_score(q, items[i]);
    if (s >= 0) hit.emplace_back(s, static_cast<int>(i));
  }
  if (!q.empty()) std::stable_sort(hit.begin(), hit.end(), [](auto& x, auto& y) { return x.first > y.first; });
  std::vector<int> out;
  for (size_t i = 0; i < hit.size() && i < limit; ++i) out.push_back(hit[i].second);
  return out;
}

std::vector<uint8_t> chat_layout(const int64_t* ts, const int64_t* sender, size_t n, int tz, int gap) {
  std::vector<uint8_t> f(n, 0);
  auto day = [&](size_t i) { return floordiv(ts[i] / 1000 + tz, 86400); };
  auto same_cluster = [&](size_t a, size_t b) {  // b directly after a
    return day(a) == day(b) && sender[a] == sender[b] && (ts[b] - ts[a]) <= static_cast<int64_t>(gap) * 1000;
  };
  for (size_t i = 0; i < n; ++i) {
    if (i == 0 || day(i) != day(i - 1)) f[i] |= kDayStart;
    if (i == 0 || !same_cluster(i - 1, i)) f[i] |= kClusterFirst;
    if (i + 1 == n || !same_cluster(i, i + 1)) f[i] |= kClusterLast;
  }
  return f;
}

std::vector<float> radar_points(const float* v, size_t n, float max_val, float cx, float cy, float r) {
  std::vector<float> out(2 * n, 0.f);
  if (n < 3 || max_val <= 0.f) return out;
  const double pi = 3.14159265358979323846;
  for (size_t i = 0; i < n; ++i) {
    double ang = -pi / 2 + 2 * pi * static_cast<double>(i) / static_cast<double>(n);
    float frac = std::min(1.f, std::max(0.f, v[i] / max_val));
    out[2 * i] = cx + static_cast<float>(std::cos(ang)) * r * frac;
    out[2 * i + 1] = cy + static_cast<float>(std::sin(ang)) * r * frac;
  }
  return out;
}

std::string csv_build(const std::vector<std::string_view>& cells, size_t cols) {
  std::string out = "\xEF\xBB\xBF";
  if (cols == 0) return out;
  for (size_t i = 0; i < cells.size(); ++i) {
    std::string c(cells[i]);
    if (!c.empty() && std::string("=+-@\t\r").find(c[0]) != std::string::npos && !fully_numeric(c)) c.insert(0, "'");
    if (c.find_first_of(",\"\r\n") != std::string::npos) {
      std::string q = "\"";
      for (char ch : c) { if (ch == '"') q += '"'; q += ch; }
      c = q + "\"";
    }
    out += c;
    out += ((i + 1) % cols == 0) ? "\r\n" : ",";
  }
  if (cells.size() % cols != 0) out += "\r\n";
  return out;
}

std::string format_uid(std::string_view u) {
  if (u.size() != 16 || !std::all_of(u.begin(), u.end(), [](unsigned char c) { return std::isdigit(c) != 0; })) return std::string(u);
  std::string out;
  for (size_t i = 0; i < 16; ++i) { if (i && i % 4 == 0) out += ' '; out += u[i]; }
  return out;
}

}  // namespace gf
