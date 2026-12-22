// Re-Jeweled on Android, on ReXGlue v0.10.0 (the SDK fork the Earthworm Jim and Rayman ports run on).
// Only the Android build compiles this file (native/CMakeLists.txt). The desktop build is the root CMakeLists.txt.
#if defined(__ANDROID__)

#include <cstdlib>
#include <filesystem>
#include <initializer_list>
#include <memory>
#include <system_error>

#include <rex/cvar.h>
#include <rex/filesystem.h>
#include <rex/logging.h>
#include <rex/rex_app.h>
#include <jni.h>
#include <vector>
#if defined(REX_GUEST_TRACE)
#include "guest_trace.h"
#endif

#include "generated/default/bejeweled_init.h"  // PPCImageConfig, from the translation in generated/default

class RejeweledAndroidApp : public rex::ReXApp {
 public:
  using rex::ReXApp::ReXApp;

  static std::unique_ptr<rex::ui::WindowedApp> Create(rex::ui::WindowedAppContext& ctx) {
    return std::unique_ptr<RejeweledAndroidApp>(new RejeweledAndroidApp(ctx, "bejeweled", PPCImageConfig));
  }

 protected:
  // GameActivity sets REX_APP_FOLDER to files/rejeweled, the folder the importer fills with game/.
  // The SDK's executable folder is not usable on Android, so every path is given here.
  void OnConfigurePaths(rex::PathConfig& paths) override {
    const char* folder = std::getenv("REX_APP_FOLDER");
    if (!folder || !*folder) return;  // not started by GameActivity: the SDK's defaults
    const std::filesystem::path app(folder);
    paths.game_data_root = app / "game";
    paths.user_data_root = app / "user";
    paths.cache_root = app / "cache";
    paths.config_path = app / "rejeweled.toml";
  }

  // Same as the desktop build (src/bejeweled_app.h). Set here, not in OnPostInitLogging: the cvar is not
  // registered yet at that point in this build (the log says "cvar ... no existe").
  void OnPostSetup() override {
    rex::cvar::SetFlagByName("execute_unclipped_draw_vs_on_cpu", "true");
  }

  // Port defaults. Each applies only when the player has not set the value.
  void OnPostInitLogging() override {
    LogGameFiles();
    SetDefault("gpu_plugin", "xenos");
    // The game binds textures whose fetch constant type is 0. Without this the runtime unbinds them: no textures.
    SetDefault("gpu_allow_invalid_fetch_constants", "true");
    // The game paces itself by real elapsed time; submitting at every primary buffer end stalls it.
    SetDefault("vulkan_submit_on_primary_buffer_end", "false");
    // The game is 720p. present_letterbox keeps its 16:9 shape (GameActivity passes the player's choice).
    SetDefault("present_letterbox", "true");
    SetDefault("video_mode_width", "1280");
    SetDefault("video_mode_height", "720");
  }

 private:
  // Logs whether the files the importer installed are where the runtime will look for them. A missing file here
  // explains a game that never reaches its title screen.
  static void LogGameFiles() {
    const char* folder = std::getenv("REX_APP_FOLDER");
    if (!folder || !*folder) {
      REXLOG_ERROR("REX_APP_FOLDER vacío: GameActivity no pasó la carpeta de la app, el juego usa rutas por defecto");
      return;
    }
    const std::filesystem::path game = std::filesystem::path(folder) / "game";
    REXLOG_INFO("Carpeta de datos del juego: {}", game.string());
    for (const char* name : {"Default.xex", "blitz.pak", "blitzgfx.pak", "blitztitle.pak", "blitz.xpr"}) {
      std::error_code ec;
      const auto size = std::filesystem::file_size(game / name, ec);
      if (ec) {
        REXLOG_ERROR("Falta {} en la carpeta de datos: {}", name, ec.message());
      } else {
        REXLOG_INFO("{}: {} bytes", name, size);
      }
    }
  }

  static void SetDefault(const char* name, const char* value) {
    if (rex::cvar::GetFlagInfo(name) == nullptr) {  // not registered in this build
      REXLOG_INFO("cvar {} no existe en esta build: no se aplica {}", name, value);
      return;
    }
    if (rex::cvar::HasNonDefaultValue(name)) return;  // set explicitly: keep it
    rex::cvar::SetFlagByName(name, value);
  }
};

REX_DEFINE_APP(bejeweled, RejeweledAndroidApp::Create)

#endif  // __ANDROID__

namespace rex::input::nop {
void SetAndroidTouchButtons(uint16_t buttons);  // patch 0013: the NOP pad's buttons on Android
}

// GameActivity.setTouchButtons(): a screen tap presses XINPUT_GAMEPAD_A (0x1000) for the guest's pad.
extern "C" JNIEXPORT void JNICALL Java_com_rejeweled_hd_GameActivity_setTouchButtons(JNIEnv*, jobject, jint buttons) {
  const uint16_t value = static_cast<uint16_t>(buttons);
  static uint16_t last_logged = 0xFFFF;  // diagnostic: log each change once, not every touch event
  if (value != last_logged) {
    REXLOG_INFO("[touch] buttons=0x{:04X}", value);
    last_logged = value;
  }
  rex::input::nop::SetAndroidTouchButtons(value);
}

// GameActivity.guestTraceSnapshot(): the newest guest function names (empty unless built with RJ_GUEST_TRACE).
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_rejeweled_hd_GameActivity_guestTraceSnapshot(JNIEnv* env, jobject) {
  jclass stringClass = env->FindClass("java/lang/String");
#if defined(REX_GUEST_TRACE)
  constexpr unsigned kMax = rex_guest_trace::kCapacity;
  std::vector<const char*> names(kMax);
  unsigned n = rex_guest_trace::Snapshot(names.data(), kMax);
  jobjectArray result = env->NewObjectArray(static_cast<jsize>(n), stringClass, nullptr);
  for (unsigned i = 0; i < n; ++i) {
    jstring s = env->NewStringUTF(names[i]);
    env->SetObjectArrayElement(result, static_cast<jsize>(i), s);
    env->DeleteLocalRef(s);  // 32k local refs would overflow the JNI frame otherwise
  }
  return result;
#else
  return env->NewObjectArray(0, stringClass, nullptr);
#endif
}
