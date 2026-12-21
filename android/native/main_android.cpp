// Re-Jeweled on Android, on ReXGlue v0.10.0 (the SDK fork the Earthworm Jim and Rayman ports run on).
// Only the Android build compiles this file (native/CMakeLists.txt). The desktop build is the root CMakeLists.txt.
#if defined(__ANDROID__)

#include <cstdlib>
#include <filesystem>
#include <memory>

#include <rex/cvar.h>
#include <rex/filesystem.h>
#include <rex/logging.h>
#include <rex/rex_app.h>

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

  // Port defaults. Each applies only when the player has not set the value.
  void OnPostInitLogging() override {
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
  static void SetDefault(const char* name, const char* value) {
    if (rex::cvar::GetFlagInfo(name) == nullptr) return;  // not registered in this build
    if (rex::cvar::HasNonDefaultValue(name)) return;      // set explicitly: keep it
    rex::cvar::SetFlagByName(name, value);
  }
};

REX_DEFINE_APP(bejeweled, RejeweledAndroidApp::Create)

#endif  // __ANDROID__
