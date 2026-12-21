// JNI entry for the XCTD decoder (tools/xctd/xctd.cpp, copied here unchanged). xctd.cpp keeps its own main();
// it is renamed while included, so the file compiles into librejeweled_xctd.so with the Android toolchain.
#include <jni.h>

#define main xctd_cli_main
#include "xctd.cpp"
#undef main

// NativeBridge.decodeXctdNative(input, output): 0 on success, the decoder's exit code otherwise.
extern "C" JNIEXPORT jint JNICALL Java_com_rejeweled_hd_NativeBridge_decodeXctdNative(JNIEnv* env, jclass, jstring input,
                                                                                    jstring output) {
  const char* in_path = env->GetStringUTFChars(input, nullptr);
  const char* out_path = env->GetStringUTFChars(output, nullptr);
  if (!in_path || !out_path) {
    if (in_path) env->ReleaseStringUTFChars(input, in_path);
    if (out_path) env->ReleaseStringUTFChars(output, out_path);
    return 6;
  }
  char program[] = "xctd";
  char* argv[] = {program, const_cast<char*>(in_path), const_cast<char*>(out_path), nullptr};
  const int rc = xctd_cli_main(3, argv);
  env->ReleaseStringUTFChars(input, in_path);
  env->ReleaseStringUTFChars(output, out_path);
  return rc;
}
