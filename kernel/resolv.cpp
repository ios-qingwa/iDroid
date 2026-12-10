// SPDX-License-Identifier: GPL-3.0-or-later
//
// The guest's resolver: the DNS servers of this phone, written into the guest's root.
// See resolv.h for what this is for.

#include "resolv.h"

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "log.h"
#include "path.h"

namespace idroid::net {
namespace {

// The device's DNS servers: the system properties Android keeps them in. The nameserver
// in /etc/resolv.conf is the stub resolver on the loopback, which the guest cannot reach
// (its traffic goes through the kernel's bridged sockets, and the loopback of the guest
// is the loopback of the device, where the stub listens for the device's own apps only),
// so the real ones are used.
bool system_property(const char* key, std::string* out) {
  FILE* f = popen("getprop", "r");
  if (!f) return false;
  char line[256];
  bool found = false;
  while (fgets(line, sizeof line, f)) {
    size_t n = strlen(line);
    while (n && (line[n - 1] == '\n' || line[n - 1] == '\r')) line[--n] = 0;
    size_t lb = std::string(line).find('[');
    size_t rb = std::string(line).find(']');
    if (lb == std::string::npos || rb == std::string::npos || rb <= lb) continue;
    if (std::string(line).substr(lb + 1, rb - lb - 1) != key) continue;
    std::string value = line + rb + 2;
    if (value.empty()) continue;
    *out = value;
    found = true;
    break;
  }
  pclose(f);
  return found;
}

// A DNS server address, if it looks like one.
bool is_address(const std::string& s) {
  if (s.empty()) return false;
  int dots = 0;
  for (char c : s) {
    if (c == '.') ++dots;
    else if (!((c >= '0' && c <= '9') || c == ':' || (c >= 'a' && c <= 'f') ||
               (c >= 'A' && c <= 'F'))) return false;
  }
  return dots > 0;
}

// Adds a server to the list, if it is one and not there yet.
void add(std::vector<std::string>* servers, const std::string& v) {
  if (v.empty() || !is_address(v)) return;
  for (const auto& s : *servers) if (s == v) return;
  servers->push_back(v);
}

}  // namespace

void write_resolv_conf() {
  std::vector<std::string> servers;
  for (const char* key : {"net.dns1", "net.dns2", "net.dns3", "net.dns4"}) {
    std::string v;
    if (system_property(key, &v)) add(&servers, v);
  }
  if (servers.empty()) {
    // No property: the host's own resolv.conf, whose nameserver may be the loopback
    // stub (which the guest cannot use) or a real one.
    if (FILE* f = fopen("/etc/resolv.conf", "r")) {
      char line[256];
      while (fgets(line, sizeof line, f)) {
        char* p = line;
        while (*p == ' ' || *p == '\t') ++p;
        if (strncmp(p, "nameserver", 10) != 0) continue;
        p += 10;
        while (*p == ' ' || *p == '\t') ++p;
        std::string v(p);
        while (!v.empty() && (v.back() == '\n' || v.back() == '\r' || v.back() == ' ')) v.pop_back();
        if (v == "127.0.0.1" || v == "::1") continue;
        add(&servers, v);
      }
      fclose(f);
    }
  }
  if (servers.empty()) return;

  // The guest's /etc is a symlink to /private/etc in the firmware's root.
  char host_path[4096];
  snprintf(host_path, sizeof host_path, "%s/private/etc/resolv.conf", path::root());
  if (FILE* f = fopen(host_path, "r")) {
    // The firmware's own file: leave it alone.
    fclose(f);
    return;
  }
  std::string text;
  for (const auto& s : servers) text += "nameserver " + s + "\n";
  text += "options timeout:5 attempts:2\n";
  FILE* f = fopen(host_path, "w");
  if (!f) {
    // No /private/etc (an unprepared root): try /etc directly.
    snprintf(host_path, sizeof host_path, "%s/etc/resolv.conf", path::root());
    f = fopen(host_path, "w");
  }
  if (!f) return;
  fwrite(text.data(), 1, text.size(), f);
  fclose(f);
  ILOG(kTrap, "resolv.conf: %zu name%s", servers.size(), servers.size() == 1 ? "" : "s");
}

}  // namespace idroid::net
