#!/bin/bash
# Builds the RetroArch inside FITA from its own source:
#   bash tools/retroarch/build.sh arm64-v8a [x86_64]
# Needs Android's NDK. The versions and their commits are fixed here.
# What is different from RetroArch's own app:
#   - it hears commands (HAVE_COMMAND: RetroArch did the same after 1.22.2)
#   - no Storage Access Framework: FITA hands it real paths
#   - with "Pause when not in focus" off it goes on when the other screen is touched
#   - it tells how the game is going (FITA_GAME) and takes a save slot by its number (FITA_SLOT)
#   - a setting of the shader can be changed while the game goes on (FITA_TUNE)
#   - settings that are changed beside a core's override are kept, too
#   - it gives the game's picture, as the core drew it or as it is seen (FITA_PICTURE)
#   - Start and Select open FITA's panel where the activity has one, with the game held (FITA_MENU opens RetroArch's own)
#   - no command is lost: each is kept until RetroArch has acted on it
#   - its screen on Android is FITA's (PlayerActivity.kt)
set -euo pipefail
VERSION=v1.22.2
COMMIT=69a4f0ea1e8aaf442ae4858f2e7f2b31a1776576
here="$(cd "$(dirname "$0")/../.." && pwd)"
ndk="${RETROARCH_NDK:?Where NDK 22 is}"
src="$(mktemp -d)"; trap 'rm -rf "$src"' EXIT
git clone -q --depth 1 -b "$VERSION" https://github.com/libretro/RetroArch "$src/ra"
[[ "$(git -C "$src/ra" rev-parse HEAD)" == "$COMMIT" ]] || { echo "Not the RetroArch FITA knows"; exit 1; }
mk="$src/ra/pkg/android/phoenix-common/jni/Android.mk"
sed -i 's/-DHAVE_NETWORK_CMD \\/-DHAVE_NETWORK_CMD -DHAVE_COMMAND \\/; s/^HAVE_SAF := 1/HAVE_SAF := 0/; s/^LOCAL_LDLIBS += -lOpenSLES -lz/&\nLOCAL_LDFLAGS += -Wl,-z,max-page-size=16384/' "$mk"
[[ $(grep -c 'HAVE_COMMAND\|^HAVE_SAF := 0\|max-page-size' "$mk") == 3 ]] || { echo "The changes don't fit"; exit 1; }
python3 - "$src/ra/input/drivers/android_input.c" <<'PY'
import sys
p = sys.argv[1]; s = open(p).read()
def put(old, new):
    global s
    assert s.count(old) == 1, old
    s = s.replace(old, new)
# Behind another app it still has to stop: before Android takes its window away.
put("""         android_app->activityState = cmd;
         scond_broadcast(android_app->cond);
         slock_unlock(android_app->mutex);
""", """         android_app->activityState = cmd;
         if (fita_away(cmd) && !config_get_ptr()->bools.pause_nonactive)
            android_app->unfocused = true;
         scond_broadcast(android_app->cond);
         slock_unlock(android_app->mutex);
         if (fita_away(cmd) && !config_get_ptr()->bools.pause_nonactive)
         {
            runloop_state_get_ptr()->flags |= (RUNLOOP_FLAG_PAUSED | RUNLOOP_FLAG_IDLE);
            video_driver_set_stub_frame();
         }
""")
# FITA's panel lies over the game, which is still seen: only when both go it has to stop.
put("""      case APP_CMD_TERM_WINDOW:
""", """      case APP_CMD_TERM_WINDOW:
         if (fita_panel_open)
         {
            runloop_state_get_ptr()->flags |= (RUNLOOP_FLAG_PAUSED | RUNLOOP_FLAG_IDLE);
            video_driver_set_stub_frame();
         }
""")
put("""            video_driver_unset_stub_frame();

            if (enable_accelerometer)
""", """            video_driver_unset_stub_frame();
            if (fita_panel_open)
            {
               /* Held when the panel opened, with its sound. */
               fita_panel_open = false;
               runloop_st->flags |= RUNLOOP_FLAG_PAUSED;
               command_event(CMD_EVENT_UNPAUSE, NULL);
            }

            if (enable_accelerometer)
""")
start = s.index("static void android_input_poll_main_cmd(void)")
s = s[:start] + """extern bool fita_panel_open;
static bool fita_away(int cmd) { return cmd == (fita_panel_open ? APP_CMD_STOP : APP_CMD_PAUSE); }

""" + s[start:]
put("""      case APP_CMD_LOST_FOCUS:
""", """      case APP_CMD_LOST_FOCUS:
         if (!config_get_ptr()->bools.pause_nonactive)
            break;
""")
open(p, "w").write(s)
PY
python3 - "$src/ra" <<'PY'
import sys
def put(name, old, new):
    p = sys.argv[1] + "/" + name; s = open(p).read()
    assert s.count(old) == 1, old
    open(p, "w").write(s.replace(old, new))
put("command.h", """bool command_get_status(command_t *cmd, const char* arg);
""", """bool command_get_status(command_t *cmd, const char* arg);
bool command_fita_game(command_t *cmd, const char* arg);
bool command_fita_slot(command_t *cmd, const char* arg);
bool command_fita_tune(command_t *cmd, const char* arg);
bool command_fita_menu(command_t *cmd, const char* arg);
bool command_fita_picture(command_t *cmd, const char* arg);
""")
put("command.h", """   { "GET_STATUS",       command_get_status,       "No argument" },
""", """   { "GET_STATUS",       command_get_status,       "No argument" },
   { "FITA_GAME",        command_fita_game,        "No argument" },
   { "FITA_SLOT",        command_fita_slot,        "<slot number>" },
   { "FITA_TUNE",        command_fita_tune,        "<setting> <value>" },
   { "FITA_MENU",        command_fita_menu,        "No argument" },
   { "FITA_PICTURE",     command_fita_picture,     "<raw or seen> <x> <y> <width> <height> <file>" },
""")
put("command.c", """bool command_get_status(command_t *cmd, const char* arg)
{""", """/* FITA_GAME paused fast slow mute shown slot frames microseconds disc discs path-of-the-states */
bool command_fita_game(command_t *cmd, const char* arg)
{
   char reply[PATH_MAX_LENGTH + 256];
   settings_t *settings        = config_get_ptr();
   runloop_state_t *runloop_st = runloop_state_get_ptr();
   disk_control_interface_t *disk = &runloop_st->system.disk_control;
   int disc                    = 0;
   int discs                   = 0;
   int _len;
   if (disk->cb.get_num_images && disk->cb.get_image_index)
   {
      discs                    = (int)disk->cb.get_num_images();
      disc                     = (int)disk->cb.get_image_index();
   }
   _len                        = snprintf(reply, sizeof(reply),
         "FITA_GAME %d %d %d %d %d %d %llu %lld %d %d %s",
         (runloop_st->flags & RUNLOOP_FLAG_PAUSED)     ? 1 : 0,
         (runloop_st->flags & RUNLOOP_FLAG_FASTMOTION) ? 1 : 0,
         (runloop_st->flags & RUNLOOP_FLAG_SLOWMOTION) ? 1 : 0,
         *(audio_get_bool_ptr(AUDIO_ACTION_MUTE_ENABLE)) ? 1 : 0,
         settings->bools.video_fps_show ? 1 : 0,
         settings->ints.state_slot,
         (unsigned long long)video_state_get_ptr()->frame_count,
         (long long)cpu_features_get_time_usec(),
         disc, discs,
         runloop_st->name.savestate);
   if (_len <= 0 || _len >= (int)sizeof(reply))
      return false;
   cmd->replier(cmd, reply, (size_t)_len);
   return true;
}

bool command_fita_slot(command_t *cmd, const char* arg)
{
   int slot = (int)strtol(arg, NULL, 10);
   if (slot < 0 || slot > 999)
      return false;
   config_get_ptr()->ints.state_slot = slot;
   return true;
}

/* RetroArch's own menu, also where Start and Select are for FITA's panel. */
bool command_fita_menu(command_t *cmd, const char* arg)
{
   extern bool fita_menu_asked;
   if (!(menu_state_get_ptr()->flags & MENU_ST_FLAG_ALIVE))
      fita_menu_asked = true;
   cmd->state[RARCH_MENU_TOGGLE] = true;
   return true;
}

/* A game that is held is drawn again, with what has changed. */
static void fita_draw(void)
{
   if (runloop_state_get_ptr()->flags & RUNLOOP_FLAG_PAUSED)
      video_driver_cached_frame();
}

bool command_fita_tune(command_t *cmd, const char* arg)
{
   unsigned i;
   char id[64];
   float value;
   video_shader_ctx_t shader;
   if (sscanf(arg, "%63s %f", id, &value) != 2)
      return false;
   if (!video_shader_driver_get_current_shader(&shader) || !shader.data)
      return false;
   for (i = 0; i < shader.data->num_parameters; i++)
   {
      struct video_shader_parameter *param = &shader.data->parameters[i];
      if (strcmp(param->id, id))
         continue;
      param->current = value < param->minimum ? param->minimum : value > param->maximum ? param->maximum : value;
      fita_draw();
      return true;
   }
   fita_draw();
   return false;
}

/* FITA_PICTURE raw|seen x y width height file. Writes a part of the game's picture (no width: all of it), 4 bytes a
 * pixel from the top: as the core drew it, or with its shader. Answers what it wrote, how big that is, the core's
 * picture and the one on the screen. "hw": the core draws on the graphics chip, and only "seen" can be had. */
bool command_fita_picture(command_t *cmd, const char* arg)
{
   char kind[8];
   char reply[128];
   struct video_viewport vp;
   video_driver_state_t *video_st = video_state_get_ptr();
   const uint8_t *data            = (const uint8_t*)video_st->frame_cache_data;
   uint8_t *seen                  = NULL;
   uint8_t *row                   = NULL;
   FILE *out                      = NULL;
   const char *said               = "none";
   int x = 0, y = 0, w = 0, h = 0, at = 0, i, j, _len, all_w, all_h;
   if (sscanf(arg, "%7s %d %d %d %d %n", kind, &x, &y, &w, &h, &at) != 5 || !at || !arg[at])
      return false;
   memset(&vp, 0, sizeof(vp));
   video_driver_get_viewport_info(&vp);
   all_w = (int)video_st->frame_cache_width;
   all_h = (int)video_st->frame_cache_height;
   if (!strcmp(kind, "seen"))
   {
      all_w = (int)vp.width;
      all_h = (int)vp.height;
      if (      all_w > 0 && all_h > 0 && video_st->current_video->read_viewport
            && (seen = (uint8_t*)malloc((size_t)all_w * all_h * 3))
            && video_st->current_video->read_viewport(video_st->data, seen, false))
         said = "seen";
   }
   else if (data == (const uint8_t*)RETRO_HW_FRAME_BUFFER_VALID)
      said = "hw";
   else if (data && all_w > 0 && all_h > 0)
      said = "raw";
   if (w <= 0) { x = 0; w = all_w; }
   if (h <= 0) { y = 0; h = all_h; }
   if (x < 0) x = 0;
   if (y < 0) y = 0;
   if (w > all_w - x) w = all_w - x;
   if (h > all_h - y) h = all_h - y;
   if (said[0] != 'h' && said[0] != 'n')
   {
      if (w <= 0 || h <= 0 || !(row = (uint8_t*)malloc((size_t)w * 4)) || !(out = fopen(arg + at, "wb")))
         said = "none";
      else for (j = y; j < y + h; j++)
      {
         for (i = 0; i < w; i++)
         {
            uint8_t *to = row + i * 4;
            to[3] = 255;
            if (seen)
            {
               const uint8_t *p = seen + ((size_t)(all_h - 1 - j) * all_w + x + i) * 3;
               to[0] = p[2]; to[1] = p[1]; to[2] = p[0];
            }
            else if (video_st->pix_fmt == RETRO_PIXEL_FORMAT_XRGB8888)
            {
               uint32_t p = ((const uint32_t*)(data + j * video_st->frame_cache_pitch))[x + i];
               to[0] = (p >> 16) & 255; to[1] = (p >> 8) & 255; to[2] = p & 255;
            }
            else
            {
               uint16_t p = ((const uint16_t*)(data + j * video_st->frame_cache_pitch))[x + i];
               unsigned b = p & 31, r, g;
               if (video_st->pix_fmt == RETRO_PIXEL_FORMAT_0RGB1555)
               {
                  r = (p >> 10) & 31;
                  g = ((p >> 5) & 31) * 255 / 31;
               }
               else
               {
                  r = p >> 11;
                  g = ((p >> 5) & 63) * 255 / 63;
               }
               to[0] = r * 255 / 31; to[1] = g; to[2] = b * 255 / 31;
            }
         }
         fwrite(row, 4, w, out);
      }
      if (out)
         fclose(out);
   }
   free(row);
   free(seen);
   _len = snprintf(reply, sizeof(reply), "FITA_PICTURE %s %d %d %u %u %u %u", said, w, h,
         video_st->frame_cache_width, video_st->frame_cache_height, vp.width, vp.height);
   cmd->replier(cmd, reply, (size_t)_len);
   return true;
}

bool command_get_status(command_t *cmd, const char* arg)
{""")
put("input/input_driver.c", """void input_driver_poll(void)
{
""", """/* Input is polled more than once a frame. A command is kept until it was looked at. */
static bool fita_heard = true;

void input_driver_poll(void)
{
""")
put("input/input_driver.c", """         memset(input_st->command[i]->state,
                0, sizeof(input_st->command[i]->state));

         input_st->command[i]->poll(
            input_st->command[i]);
      }
   }
""", """         if (fita_heard)
            memset(input_st->command[i]->state,
                   0, sizeof(input_st->command[i]->state));

         input_st->command[i]->poll(
            input_st->command[i]);
      }
   }
   fita_heard = false;
""")
put("runloop.c", """   input_driver_collect_system_input(input_st, settings, &current_bits);
""", """   input_driver_collect_system_input(input_st, settings, &current_bits);
   fita_input_heard();
""")
# A core's override, as FITA makes one for the black bars, kept the player from changing any setting.
put("configuration.c", """   if (!conf || (flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE))
   {
      if (conf)
         config_file_free(conf);
      return false;
   }

   bool_settings   = populate_settings_bool  (settings, &bool_settings_size);
   int_settings    = populate_settings_int   (settings, &int_settings_size);
""", """   if (!conf)
      return false;

   bool_settings   = populate_settings_bool  (settings, &bool_settings_size);
   int_settings    = populate_settings_int   (settings, &int_settings_size);
""")
put("configuration.c", """   ret = config_file_write(conf, path, true);
   config_file_free(conf);

#if TARGET_OS_TV""", """   fita_own(conf, path, flags);
   ret = config_file_write(conf, path, true);
   config_file_free(conf);

#if TARGET_OS_TV""")
put("configuration.c", """/**
 * config_save_file:
 * @path            : Path that shall be written to.
 *
 * Writes a config file to disk.
 *
 * Returns: true (1) on success, otherwise returns false (0).
 **/
bool config_save_file(const char *path)
{
""", """/* What only an override says, as FITA's for the black bars, or a game for as long as it runs, stays out of the player's own settings. */
static void fita_own(config_file_t *conf, const char *path, uint32_t flags)
{
   char all[PATH_MAX_LENGTH];
   char *next             = NULL;
   char *one              = NULL;
   config_file_t *old     = NULL;
   bool driver            = video_state_get_ptr()->cached_driver_id[0] != 0;
   const char *overrides  = path_get(RARCH_PATH_CONFIG_OVERRIDE);
   if (!driver && !((flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE) && !string_is_empty(overrides)))
      return;
   old                    = config_file_new_from_path_to_string(path);
   if (driver)
      config_set_string(conf, "video_driver", video_state_get_ptr()->cached_driver_id);
   if ((flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE) && !string_is_empty(overrides))
   {
      strlcpy(all, overrides, sizeof(all));
      for (one = strtok_r(all, "|", &next); one; one = strtok_r(NULL, "|", &next))
      {
         struct config_entry_list *e;
         config_file_t *over = config_file_new_from_path_to_string(one);
         if (!over)
            continue;
         for (e = over->entries; e; e = e->next)
         {
            struct config_entry_list *was = (old && e->key) ? config_get_entry(old, e->key) : NULL;
            if (!e->key)
               continue;
            if (was && was->value)
               config_set_string(conf, e->key, was->value);
            else
               config_unset(conf, e->key);
         }
         config_file_free(over);
      }
   }
   if (old)
      config_file_free(old);
}

/* The player's settings are kept when the menu closes, too: on a handheld a game is seldom quit. */
void fita_keep(void)
{
   runloop_state_t *runloop_st = runloop_state_get_ptr();
   if (     !config_st->bools.config_save_on_exit || path_is_empty(RARCH_PATH_CONFIG)
         || (runloop_st->flags & (RUNLOOP_FLAG_REMAPS_CORE_ACTIVE | RUNLOOP_FLAG_REMAPS_CONTENT_DIR_ACTIVE | RUNLOOP_FLAG_REMAPS_GAME_ACTIVE)))
      return;
   config_save_file(path_get(RARCH_PATH_CONFIG));
}

/**
 * config_save_file:
 * @path            : Path that shall be written to.
 *
 * Writes a config file to disk.
 *
 * Returns: true (1) on success, otherwise returns false (0).
 **/
bool config_save_file(const char *path)
{
""")
put("command.c", """               if (runloop_st->flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE)
               {
                  msg_cat = MESSAGE_QUEUE_CATEGORY_ERROR;
""", """               if (false)
               {
                  msg_cat = MESSAGE_QUEUE_CATEGORY_ERROR;
""")
put("retroarch.c", """      else
         input_remapping_restore_global_config(true, false);

#ifdef HAVE_CONFIGFILE
      if (runloop_st->flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE)
""", """      else
         input_remapping_restore_global_config(true, false);

#ifdef HAVE_CONFIGFILE
      fita_keep();
      if (runloop_st->flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE)
""")
put("retroarch.c", """bool retroarch_main_quit(void)
{
""", """extern void fita_keep(void);
bool retroarch_main_quit(void)
{
""")
put("runloop.c", """#ifdef HAVE_CONFIGFILE
   if (runloop_st->flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE)
""", """#ifdef HAVE_CONFIGFILE
   fita_keep();
   if (runloop_st->flags & RUNLOOP_FLAG_OVERRIDES_ACTIVE)
""")
put("menu/menu_driver.c", """void retroarch_menu_running_finished(bool quit)
{
""", """extern void fita_keep(void);
void retroarch_menu_running_finished(bool quit)
{
""")
put("menu/menu_driver.c", """      menu_st->flags &= ~MENU_ST_FLAG_ALIVE;
      menu_driver_toggle(
            video_st->current_video,
            video_st->data,
            menu,
            menu_input,
            settings,
            menu_st->flags & MENU_ST_FLAG_ALIVE,
""", """      if (!quit && (menu_st->flags & MENU_ST_FLAG_ALIVE))
         fita_keep();
      menu_st->flags &= ~MENU_ST_FLAG_ALIVE;
      menu_driver_toggle(
            video_st->current_video,
            video_st->data,
            menu,
            menu_input,
            settings,
            menu_st->flags & MENU_ST_FLAG_ALIVE,
""")
put("runloop.c", """void runloop_event_deinit_core(void)
{
""", """extern void fita_keep(void);
void runloop_event_deinit_core(void)
{
""")
# Asked twice, it would take the empty picture for the real one and stay black.
put("gfx/video_driver.c", """   video_st->frame_bak            = video_st->current_video->frame;
""", """   if (video_st->frame_bak)
      return;
   video_st->frame_bak            = video_st->current_video->frame;
""")
put("runloop.c", """         else
            retroarch_menu_running();
      }
      /* Initial menu toggle on startup */
""", """         else
         {
            extern bool fita_panel(void);
            if (core_is_running && !core_type_is_dummy && fita_panel())
               command_event(CMD_EVENT_PAUSE, NULL);
            else
               retroarch_menu_running();
         }
      }
      /* Initial menu toggle on startup */
""")
put("frontend/drivers/platform_unix.c", """static void frontend_android_get_name(char *s, size_t len)
{""", """/* FITA's panel is open over the game. */
bool fita_panel_open = false;
/* The next time it is RetroArch's own menu. */
bool fita_menu_asked = false;

bool fita_panel(void)
{
   jclass class;
   jmethodID open;
   jboolean opens = JNI_FALSE;
   JNIEnv *env    = jni_thread_getenv();
   bool own       = fita_menu_asked;
   fita_menu_asked = false;
   if (own || !env || !g_android)
      return false;
   class          = (*env)->GetObjectClass(env, g_android->activity->clazz);
   open           = (*env)->GetMethodID(env, class, "openPanel", "()Z");
   if (open)
      opens       = (*env)->CallBooleanMethod(env, g_android->activity->clazz, open);
   if ((*env)->ExceptionCheck(env))
   {
      (*env)->ExceptionClear(env);
      opens       = JNI_FALSE;
   }
   (*env)->DeleteLocalRef(env, class);
   fita_panel_open = opens;
   return opens;
}

static void frontend_android_get_name(char *s, size_t len)
{""")
put("input/input_driver.h", """void input_driver_collect_system_input(input_driver_state_t *input_st,""", """void fita_input_heard(void);

void input_driver_collect_system_input(input_driver_state_t *input_st,""")
put("input/input_driver.c", """void input_driver_collect_system_input(input_driver_state_t *input_st,""", """void fita_input_heard(void) { fita_heard = true; }

void input_driver_collect_system_input(input_driver_state_t *input_st,""")
put("command.c", """#include "autosave.h"
""", """#include <features/features_cpu.h>
#include "autosave.h"
""")
PY
"$ndk/ndk-build" -j"$(nproc)" -C "$src/ra/pkg/android/phoenix-common/jni" APP_ABI="$*" APP_PLATFORM=android-28 NDK_OUT="$src/obj" NDK_LIBS_OUT="$src/libs" > "$src/log" 2>&1 || { grep -n "error" "$src/log" | head -40; tail -20 "$src/log"; exit 1; }
for abi in "$@"; do
  out="$here/app/src/main/jniLibs/$abi"; mkdir -p "$out"; find "$src/libs/$abi" -name '*.so' -exec cp {} "$out/" \;
  ls -l "$out"
done

# How each controller's buttons lie, and what RetroArch knows about each core.
pick() { git init -q "$src/$1"; git -C "$src/$1" fetch -q --depth 1 "https://github.com/libretro/$1" "${2:-HEAD}"; git -C "$src/$1" checkout -q FETCH_HEAD; echo "$1 $(git -C "$src/$1" rev-parse HEAD)"; }
pick retroarch-joypad-autoconfig
pick libretro-core-info
# The icons and letters of RetroArch's menus.
pick retroarch-assets dd61d066d981ee34a7dc9ca56d98b78dcaa30855
mkdir -p "$src/pack/assets/xmb" "$src/pack/assets/pkg"
( cd "$src/retroarch-assets"; cp -r glui ozone "$src/pack/assets/"; cp -r xmb/monochrome "$src/pack/assets/xmb/"; cp COPYING "$src/pack/assets/"
  for f in osd-font fallback-font chinese-fallback-font korean-fallback-font; do cp "pkg/$f.ttf" "$src/pack/assets/pkg/"; done )
find "$src/pack/assets" -name '*.md' -delete
mkdir -p "$src/pack/autoconfig" "$src/pack/info" "$here/app/src/main/assets/player"
cp -r "$src/retroarch-joypad-autoconfig/android" "$src/pack/autoconfig/"
cp "$src/libretro-core-info"/*_libretro.info "$src/pack/info/"
rm -f "$here/app/src/main/assets/player/pack.zip"
( cd "$src/pack" && zip -qr -9 "$here/app/src/main/assets/player/pack.zip" . )
ls -l "$here/app/src/main/assets/player"
