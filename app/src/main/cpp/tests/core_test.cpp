#include "../core.hpp"
#include <cassert>
#include <cstdio>
using namespace gf;
int main() {
  // tokens
  assert(estimate_tokens("") == 0);
  assert(estimate_tokens("abcdefgh") == 2);
  assert(estimate_tokens("\xE0\xA4\xA8\xE0\xA4\xAE") == 2);  // two Devanagari chars -> ceil(1.4)
  // emails
  auto e = extract_emails("Contact: Rajat.Jha@Gmail.com, second: a_b+c@sub.example.org; dup rajat.jha@gmail.com. bad@x, @nope.com, x@y.c");
  assert(e.size() == 2 && e[0] == "rajat.jha@gmail.com" && e[1] == "a_b+c@sub.example.org");
  assert(extract_emails("a@b.co c@d.co e@f.co", 2).size() == 2);
  // fuzzy
  std::vector<std::string_view> names = {"Karkotak", "Rajat Jha", "Sushan Xio", "rajeev"};
  auto r = fuzzy_rank("raj", names, 10);
  assert(r.size() == 2 && (r[0] == 1 || r[0] == 3));
  assert(fuzzy_rank("zzz", names, 10).empty());
  assert(fuzzy_rank("", names, 3).size() == 3 && fuzzy_rank("", names, 3)[0] == 0);
  assert(fuzzy_score("kk", "Karkotak") > 0 && fuzzy_score("kx", "Karkotak") == -1);
  // layout: tz +5:45 = 20700 s. 2026-12-15 00:00 UTC = 1797292800 s
  int64_t base = 1797292800000LL;
  int64_t ts[5] = {base, base + 60000, base + 120000, base + 3600000, base + 86400000LL};
  int64_t sd[5] = {1, 1, 2, 2, 2};
  auto f = chat_layout(ts, sd, 5, 20700, 300);
  assert(f[0] == (kDayStart | kClusterFirst));
  assert(f[1] == kClusterLast);                      // same sender within gap, next is another sender
  assert(f[2] == (kClusterFirst | kClusterLast));    // gap to next message > 300 s
  assert(f[3] == (kClusterFirst | kClusterLast));    // gap before, next message is on a new day
  assert(f[4] == (kDayStart | kClusterFirst | kClusterLast));
  // radar
  float v[5] = {100, 50, 0, 100, 25};
  auto p = radar_points(v, 5, 100, 0, 0, 10);
  assert(p.size() == 10 && p[0] > -0.01f && p[0] < 0.01f && p[1] < -9.9f);  // first axis points up at full radius
  assert(p[4] == 0.f || (p[4] > -0.01f && p[4] < 0.01f));
  assert(radar_points(v, 2, 100, 0, 0, 10)[0] == 0.f);
  // csv
  std::vector<std::string_view> c = {"name", "note", "a,b", "say \"hi\"", "=SUM(A1)", "-5", "-x", "line\nbreak"};
  auto s = csv_build(c, 2);
  assert(s.rfind("\xEF\xBB\xBF", 0) == 0);
  assert(s.find("\"a,b\"") != std::string::npos && s.find("\"say \"\"hi\"\"\"") != std::string::npos);
  assert(s.find("'=SUM(A1),-5\r\n") != std::string::npos);  // formula guarded, number untouched
  assert(s.find("'-5") == std::string::npos && s.find("'-x") != std::string::npos);
  // uid
  assert(format_uid("0123456789012345") == "0123 4567 8901 2345" && format_uid("king_09") == "king_09");
  std::puts("core tests passed");
  return 0;
}
