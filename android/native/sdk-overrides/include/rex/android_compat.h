// Android compatibility shim for the ReXGlue SDK build (workflow: -include, SDK build only).
//
// Forced into every SDK translation unit with -include, so the SDK does not need its
// upstream headers edited. Android-only: other platforms compile this file to nothing.
//
// 1. rex::GetAndroidApiLevel is used by memory_posix.cpp and threading_posix.cpp but is not declared
//    for Android in the SDK source (v0.10.0 and v0.12.0 differ in the spelling). Bionic provides android_get_device_api_level (API 29+; the build uses API 33).
// 1b. Bionic has no robust mutexes: PTHREAD_MUTEX_ROBUST, pthread_mutexattr_setrobust and
//     pthread_mutex_consistent are supplied (setrobust fails, so the normal mutex path is used).
// 1c. rex::copy_truncating is used by threading_posix.cpp and is not declared for Android in v0.12.0.
// 2. Unused code on Android (memory_posix.cpp: parameters `path` and `access`, the helper
//    BuildSHMName). With -Werror that is an error, so these unused-* warnings are disabled.
#pragma once

#if defined(__ANDROID__)

#include <android/api-level.h>
#include <pthread.h>

#include <cerrno>
#include <cstddef>
#include <cstring>
#include <string_view>

// Bionic has no robust mutexes (threading_posix.cpp uses them off Android only, but some paths
// reference the names). Without robust mutexes an owner's death is never reported, so
// pthread_mutex_consistent has nothing to do: it succeeds.
#ifndef PTHREAD_MUTEX_ROBUST
#define PTHREAD_MUTEX_ROBUST 1
#endif
static inline int pthread_mutex_consistent(pthread_mutex_t*) {
  return 0;
}
// threading_posix.cpp tries robust mutexes and falls back when setrobust fails: ENOTSUP sends it down
// the normal path, which is the only one bionic supports.
static inline int pthread_mutexattr_setrobust(pthread_mutexattr_t*, int) {
  return ENOTSUP;
}

#if defined(__clang__)
// Unused code is normal here: the desktop branches of the SDK (X11, shared memory names, Win32 helpers)
// are compiled out on Android, and their helpers stay unused. These warnings are errors under -Werror.
#pragma clang diagnostic ignored "-Wunused-parameter"
#pragma clang diagnostic ignored "-Wunused-function"
#pragma clang diagnostic ignored "-Wunused-variable"
#pragma clang diagnostic ignored "-Wunused-const-variable"
#pragma clang diagnostic ignored "-Wunused-private-field"
// threading_posix.cpp reuses a lock name inside a nested scope (Android pre-API-26 thread names).
#pragma clang diagnostic ignored "-Wshadow"
#endif

namespace rex {

/// Copies at most dest_buffer_count - 1 characters and always terminates the destination.
/// threading_posix.cpp calls it as rex::copy_truncating; v0.12.0 does not declare it for Android.
inline size_t copy_truncating(char* dest, std::string_view source, size_t dest_buffer_count) {
  if (!dest_buffer_count) {
    return 0;
  }
  size_t copied = source.size() < dest_buffer_count - 1 ? source.size() : dest_buffer_count - 1;
  std::memcpy(dest, source.data(), copied);
  dest[copied] = '\0';
  return copied;
}

/// API level of the device the process runs on. v0.10.0's memory_posix.cpp and threading_posix.cpp call
/// GetAndroidApiLevel (lowercase "pi"); the EWJ port's v0.12 notes used GetAndroidAPILevel. Both are declared.
inline int GetAndroidAPILevel() {
  return android_get_device_api_level();
}
inline int GetAndroidApiLevel() {
  return GetAndroidAPILevel();
}

}  // namespace rex

#endif  // __ANDROID__
