// Diagnostic only (CMake option RJ_GUEST_TRACE, off in normal builds): keeps the names of the last guest functions
// that ran, in a ring buffer. GameActivity's volume-up key dumps them to the app log (see main_android.cpp).
// Used by the generated functions through REX_FUNC_PROLOGUE (generated/default/bejeweled_pch.h).
#pragma once

#include <atomic>
#include <cstddef>

namespace rex_guest_trace {

inline constexpr unsigned kCapacity = 1u << 15;  // 32768 entries, the newest ones are kept

inline const char* g_names[kCapacity];
inline std::atomic<unsigned> g_next{0};

// Called at the start of every translated guest function. Lock-free: entries from other threads may interleave.
inline void Record(const char* name) noexcept {
  g_names[g_next.fetch_add(1, std::memory_order_relaxed) & (kCapacity - 1)] = name;
}

// Copies up to `max` of the newest names, oldest first, skipping empty slots. Returns how many were copied.
inline unsigned Snapshot(const char** out, unsigned max) noexcept {
  unsigned next = g_next.load(std::memory_order_relaxed);
  unsigned count = next < kCapacity ? next : kCapacity;
  if (count > max) count = max;
  unsigned n = 0;
  for (unsigned i = next - count; i != next; ++i) {
    const char* name = g_names[i & (kCapacity - 1)];
    if (name) out[n++] = name;
  }
  return n;
}

}  // namespace rex_guest_trace

#define REX_GUEST_TRACE_RECORD(name) ::rex_guest_trace::Record(name)
