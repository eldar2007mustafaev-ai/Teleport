package com.teleport.so2;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public class ConfigManager {



    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    public static final int MAX_COMMANDS_PER_CAPSULE = 20;
    public static final int MAX_COMMAND_LENGTH = 256;
    public static final int DEFAULT_MAX_FPS = 120;
    public static final boolean DEFAULT_VOICE_ENABLED = true;

    private static final String PREFS_NAME = "so2_remote_config_vault";
    private static final String KEY_ACTIVE_JSON = "active_config_json";
    private static final String KEY_BACKUP_JSON = "backup_config_json";
    private static final String KEY_PARAM_PREFIX = "param_";

    private static final String[] ALLOWED_PREFIXES = new String[] {
            "settings put ",
            "cmd ",
            "am ",
            "setprop ",
            "device_config "
    };

    private static final String[] FORBIDDEN_SUBSTRINGS = new String[] {
            ";", "&&", "||", "|", "`", "$(", "pm uninstall"
    };

    private static final Pattern FORBIDDEN_WORDS = Pattern.compile("\\b(rm|reboot|dd|su)\\b", Pattern.CASE_INSENSITIVE);

    public static class Capsule {
        public final String id;
        public final String label;
        public final String badge;
        public final String description;
        public final boolean enabled;
        public final boolean confirm;
        public final String requires;
        public final int order;
        public final String section;
        public final List<String> commands;

        public Capsule(
                String id,
                String label,
                String badge,
                String description,
                boolean enabled,
                boolean confirm,
                String requires,
                int order,
                String section,
                List<String> commands
        ) {
            this.id = id;
            this.label = label;
            this.badge = badge;
            this.description = description;
            this.enabled = enabled;
            this.confirm = confirm;
            this.requires = requires;
            this.order = order;
            this.section = section;
            this.commands = commands;
        }
    }

    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Object lock = new Object();
    private volatile String activeConfigJson = null;
    private volatile boolean updateRequired = false;

    public ConfigManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadCachedConfigOnInit();
    }

    private void loadCachedConfigOnInit() {
        synchronized (lock) {
            String cached = prefs.getString(KEY_ACTIVE_JSON, null);
            if (cached != null && validateConfigJson(cached) == 0) {
                activeConfigJson = cached;
                return;
            }
            String backup = prefs.getString(KEY_BACKUP_JSON, null);
            if (backup != null && validateConfigJson(backup) == 0) {
                activeConfigJson = backup;
                prefs.edit().putString(KEY_ACTIVE_JSON, backup).apply();
            } else {
                activeConfigJson = null;
            }
        }
    }

    public boolean isUpdateRequired() {
        return updateRequired;
    }

    private static JSONArray buildLowLatencyInjectCommands() {
        JSONArray cmds = new JSONArray();
        cmds.put("settings put system pointer_speed 0");
        cmds.put("settings put system touch_slop 0");
        cmds.put("settings put system touch_and_hold_delay 0");
        cmds.put("settings put secure touch_and_hold_delay 0");
        cmds.put("settings put secure touch_exploration_enabled 0");
        cmds.put("settings put system input_dispatcher_max_events_per_sec 240");
        cmds.put("settings put secure touch_blocking_period 0.0");
        cmds.put("settings put secure tap_duration_threshold 0.0");
        cmds.put("settings put secure multi_press_timeout 60");
        cmds.put("settings put system motion_engine_enabled 0");
        cmds.put("settings put global always_finish_activities 0");
        cmds.put("settings put global low_power 0");
        cmds.put("settings put global window_animation_scale 0.0");
        cmds.put("settings put global transition_animation_scale 0.0");
        cmds.put("settings put global animator_duration_scale 0.0");
        cmds.put("settings put global block_untrusted_touches 0");
        cmds.put("setprop debug.input.resample 0");
        cmds.put("setprop debug.input.resampling 0");
        cmds.put("setprop debug.input.batching 0");
        cmds.put("setprop debug.sf.disable_backpressure 1");
        cmds.put("setprop debug.sf.latch_unsignaled 1");
        cmds.put("setprop debug.sf.enable_gl_backpressure 0");
        cmds.put("device_config put input_native_boot deep_press_enabled false");
        cmds.put("device_config put input_native_constants enable_outbound_event_resampling false");
        cmds.put("device_config put sensors high_sampling_rate_sensors_enabled true");
        return cmds;
    }

    private static JSONObject buildInjectCapsule(String id, String label, String badge, String desc, int order) throws Exception {
        JSONObject cap = new JSONObject();
        cap.put("id", id);
        cap.put("label", label);
        cap.put("badge", badge);
        cap.put("description", desc);
        cap.put("enabled", true);
        cap.put("confirm", false);
        cap.put("requires", "shizuku");
        cap.put("order", order);
        cap.put("section", "aim_profiles");
        cap.put("commands", buildLowLatencyInjectCommands());
        return cap;
    }

    private static String ensureBuiltInCapsulesMerged(String jsonText) {
        try {
            JSONObject root = (jsonText != null && !jsonText.trim().isEmpty())
                    ? new JSONObject(jsonText)
                    : new JSONObject();
            JSONObject payload = root.optJSONObject("payload");
            if (payload == null) {
                payload = new JSONObject();
                root.put("payload", payload);
            }
            JSONArray cleaned = new JSONArray();
            cleaned.put(buildInjectCapsule("hyper_direct", StrVault.d(20736, new byte[]{-100,-32,-104,98,-91,-123,-27,4,-30,-87,70,-105,71,-111,-44,-93,107,13,-100,7,-3,-70,58,126,-128,43,32,-67,120,-1,74,-117,102,92,-111,-119,84,-2,95,-23}), StrVault.d(20743, new byte[]{-5,-87,-72,-25,61,-13,-9,-23,-120,97,-23,-38,56,-23,28,-6,64,107,-104,-59,-90,96,-4,-59,13,14,-6,-71,107,25,125,-128,-56,107,-95,-28,90,-84,-107,81,-104,44,-113,9,-110,90,-90,-126,-70,-78,-78,51,-2,80,113,69,-70,14,85,-103,76,99,22,-56,94,24,67,-58,-73,-56}), StrVault.d(20749, new byte[]{40,37,-3,117,10,-29,106,77,52,65,-107,-114,24,-89,-77,-113,-57,-50,34,-5,87,-51,12,119,-42,-110,44,-51,-69,-19,32,118,57,0,55,-74,112,127,-123,-123,98,-57,-112,108,53,-33,-101,-14,-102,-20,88,-29,72,-75,-88,-111,76,9,-22,-104,91,-61,-104,1,50,41,-66,-3,-101,-32,33,57,95,-112,-76,-23,-40,-14,-8,78,-10,-94,108,76,41,-114,22,80,121,48,67,-47,0,102,11,117,-85,-10,121,39,-79,105,-39,-49,43,-108,-32,102,-79,112,-113,-114,123,-60,57,12,-22,-66,85,15,-15,71,-124,-117,9,-83,-75,61,-74,77,91,-76,103,94,78,48,43,80,-70,96,62,-88,-37,20,-106,-20,85,62,81,-55,-83,-29,5,24,-21,30,54,38,3,107,87,53,-123,110,92,97,-1,-71,-49,28,-17,44,42,60,-93,105,28,31,75,-60,-57,54,15,-96,94,37,55,-109,40,111,-104,-95,-113,-39,-114,-50,-8,55,80,75,-105,60,-58,26,107,87,80,79,82,-122,63,92,61,105,7,41,21,-50,-115,-109,17,118,-18,-70,2,-64,-5,-15,117,23,27,51,84,27,112,93,24,75,56,-13,102,-52,18,100,71,77,-20,76,-8,116,-105,124,64,-84,-34,-70,46,-107,-3,5,64,-112,-15,-96,123,-13,-31,114,-46,24,6,-55,-70,-23,59,105,-14,-88,-110,-11}), 1));
            cleaned.put(buildInjectCapsule("direct_1to1", StrVault.d(20767, new byte[]{117,11,-36,95,-45,-22,-88,58,3,10,-83,47,-63,-75,29,6,-81,-86,117,-112,29,57,-119,-78,5,-20,-7}), StrVault.d(20774, new byte[]{-41,-17,68,39,-71,-52,21,-98,1,99,58,-46,113,-112,-119,-66,-22,-82,105,-24,39,-35,63,-44,30,105,3,-18,63,31,42,52,34,32,-85,-78,120,67,108,118}), StrVault.d(20780, new byte[]{-114,101,39,90,-38,17,31,-106,125,-60,122,105,1,-30,-122,127,88,-38,-90,-123,-15,113,64,96,51,-52,-123,57,19,-122,-122,-111,27,124,22,-11,60,-6,17,-87,64,-40,-18,81,-50,0,82,14,125,-77,116,50,-31,-46,-109,-37,44,-55,96,-97,-57,-41,-92,81,-124,29,13,0,-48,-102,46,-70,15,114,-125,-48,-1,7,60,-121,-5,4,16,-126,-61,-50,-125,-92,-44,4,96,-64,119,-73,85,-51,-43,113,-105,29,-10,48,-16,126,-17,-100,-82,-40,28,65,117,4,16,-38,38,105,32,96,-99,98,-62,26,61,111,-123,-90,85,66,-20,60,-104,-42,9,33,-28,7,4,-32,54,7,58,-9,-119,31,46,97,91,-20,83,-123,63,57,-47,-88,43,76,-30,42,-2,-78,116,-96,75,36,108,-71,-95,18,16,-38,22,2,-126,-31,92,28,104,-45,81,-115,32}), 2));
            cleaned.put(buildInjectCapsule("vacuum_flick", StrVault.d(20798, new byte[]{-28,-37,-96,-72,22,37,72,-76,-128,-104,59,79,-7,-28,64,-70,-44,82,49,-53,109,-35,93,-2,-31,-89,-88,106,121,15,118,46,-60,-78,-107,-104,14,-108}), StrVault.d(20805, new byte[]{-104,75,67,-69,119,-46,29,-99,-103,-8,83,29,-94,-73,-92,92,5,-125,56,72,-42,-51,-38,-38,121,-86,-20,47,121,126,69,-73,47,-100,-110,-78,115,-14,84,99,-87,106,-117,100,-122,-48,64,-87,48,-6}), StrVault.d(20811, new byte[]{43,-45,-25,-24,79,-89,-13,115,-21,54,41,-47,10,6,-124,-92,-13,89,-7,10,-65,58,-34,125,-69,-43,59,-38,55,-49,-70,-85,8,11,57,108,-17,112,95,118,13,-6,-11,-17,40,94,69,-1,97,-16,98,-70,1,117,58,43,-44,93,-34,110,56,-79,-34,104,7,-12,127,-109,101,-39,96,121,61,-63,-25,-75,12,81,118,-114,17,-30,-65,27,127,65,-11,85,52,-93,-124,46,-116,-52,-40,-101,95,36,-86,-17,82,-45,45,31,-12,-60,78,-38,71,-45,54,53,121,93,69,86,109,-46,25,-117,76,-95,80,105,2,106,103,-31,-15,-52,-15,-124,92,74,-98,-128,103,49,-98,-98,122,-11,-59,-13,19,-55,-14,64,4,100,-128,-118,38,48,-76,-15,-7,76,29,-4,-34,95,-31,-38,-56,-49,-81,94,-72,119,-55,-81,-34,-30,-12,15,-79,126,-99,75,-9,-128,42,-113,-29,40,17,-4,-26,117}), 3));
            cleaned.put(buildInjectCapsule("magnet_head", StrVault.d(20829, new byte[]{-68,-5,111,-104,94,-96,48,-7,126,87,4,-97,-53,67,-70,-86,-99,57,-48,-30,-126,25,63,100,-12,-65,39,82,102,-38,30,-106,65,97,2,-9,43}), StrVault.d(20836, new byte[]{-66,65,-112,-7,111,-82,40,113,-57,-75,112,-115,-97,-94,33,-99,53,110,-103,97,4,-45,97,-18,-1,12,56,110,105,-86,18,52,68,-112,-19,-41,51,-93,-88,98,-8,-75,26,-47,101,5,17,107,-23,59,13}), StrVault.d(20842, new byte[]{95,54,0,97,39,46,11,-128,-31,-60,105,-3,32,27,9,53,-105,44,-107,-96,62,-88,-90,65,96,-100,78,-101,-69,81,117,-1,108,-29,56,71,-60,-69,-31,-87,126,-14,73,-86,-5,47,-57,-4,-13,30,127,-10,-32,122,-73,1,81,-3,55,85,-80,-44,-88,5,-35,107,2,-36,65,-83,96,0,84,-4,-128,-13,-128,-106,-48,-11,-116,111,0,-48,-37,107,33,-11,-123,-25,8,102,-65,-18,-53,104,109,38,52,-32,93,76,59,-62,-49,-96,93,75,123,57,83,39,39,-35,-17,126,-117,-88,11,22,44,120,-106,74,49,2,-110,-72,-96,10,17,77,31,-25,73,-2,-32,-23,110,-60,-57,107,-126,28,6,92,-59,-55,27,96,108,-14,-120,90,-46,92,-21,39,47,108,-58,69,77,84,117,43,15,59,-52,-61,-99,57,-104,99,38,22,-14,-18,-25,-119,-27,-44,10,103,-16,115,99,116,-42,13,109,-105,37,67,107,-76,120,114,66,125,-91}), 4));
            cleaned.put(buildInjectCapsule("stable_kalman", StrVault.d(20860, new byte[]{71,68,-128,120,-32,-72,58,10,-61,-21,-28,-97,18,113,63,46,-78,69,-122,-17,32,-119,-13,6,-8,11,6,28}), StrVault.d(20867, new byte[]{59,-69,78,-50,31,18,-75,26,-48,3,-29,39,111,115,102,24,-43,85,49,-97,-37,40,-31,110,2,55,56,-100,115,65,70,25,95,-95,-106,98,18,62,-65,-53,89,-115,82,-22,-63,-64,-90,108,-41,8,27,-76,-19,-61}), StrVault.d(20873, new byte[]{40,-39,-126,30,-123,-79,-52,-53,36,21,-93,68,16,97,52,-114,-35,-110,-23,88,87,76,-58,-104,121,-53,-103,25,-3,-107,-90,24,45,-40,-17,50,-121,-28,-112,-76,-26,-124,-59,116,-19,-126,-30,38,1,-6,-93,-18,-114,-96,-31,-86,53,-36,25,-52,-3,-121,31,-106,46,-115,76,-44,-96,10,-62,-34,6,19,21,-70,-104,-55,1,-88,58,-117,-71,89,-114,-1,16,-69,95,-13,-59,-113,20,-33,31,-12,93,-80,86,71,-36,-100,57,-121,-48,87,79,-86,-65,75,-113,-99,125,-37,-65,-115,-85,77,30,-52,-61,123,-97,-20,115,38,-31,37,66,-66,-113,-121,-10,-20,30,81,-107,-3,-120,-64,38,65,60,-101,75,122,15,-76,65,34,98,60,-109,80,115,35,-21,75,-60,32,83,-99,119,-32,-124,-56,-126,-51,-108,88,71,-100,-58,-38,34,-27,120,52,-111,-84,44,-33,-25,86,122,-128,120,-119,110,-17,112,-116,-25,35,36,58,64,-30,83,-96,83,-95,71,-82,-44,-31,28,108,-19,-38,63,-116,104,73,20,-16,55,110,-47,17,-19,90,62,121,107,-112,118,-96,-107,-42,-122,102,-123,19,-85,126,-41,-76,82,-20}), 5));
            cleaned.put(buildInjectCapsule("stable_antidrift", StrVault.d(20891, new byte[]{-23,-8,46,-9,22,100,-39,-52,-105,69,-17,42,-12,-36,52,-109,102,-42,123,64,69,-78,50,-104,-27,-107,-127,-99,-47,0,-62,-73}), StrVault.d(20898, new byte[]{111,120,121,76,66,117,43,-23,-28,-9,-52,13,90,-66,-88,-114,69,4,16,29,119,-33,-102,60,42,-38,-44,93,-49,95,-7,-2,80,27,110,-78,-17,75,-1,-54,-24,70,-1,-38,113,123,26,-23,-72,26,-56,114,12,-79,80,-117,-28,124,-72}), StrVault.d(20904, new byte[]{70,46,49,17,25,-37,-63,-8,8,124,80,67,-90,2,65,-33,29,-93,-55,115,-30,105,40,93,-81,-44,-77,21,-20,-68,76,-121,-54,-116,97,127,-121,49,-106,-75,-34,66,-5,-60,-15,31,-59,42,122,-97,6,-82,-120,30,28,-108,25,-28,-33,-128,-60,86,10,35,18,0,21,83,-64,111,-23,113,117,-83,-24,-7,-83,50,106,-125,-95,-42,-7,-119,-65,-66,57,45,99,101,-39,115,51,-36,87,-126,-29,-73,-7,-111,47,124,44,17,-98,36,-121,-122,-16,-29,-42,42,-59,6,68,-67,111,-103,25,89,-128,67,91,1,-61,46,75,62,89,94,35,-19,73,79,-33,-95,99,-98,-121,20,-67,-2,-51,-121,-11,-35,-55,-89,56,-72,-57,86,19,106,-69,120,86,76,-78,-23,24,-74,96,-42,-111,67,-47,-88,76,-103,-114,-34,66,6,21,55,-91,-70,71,-82,32,-35,15,5,69,47,52,-15,51,-41,-30,66,-96,9,74,-83,-66,102,-125,62,-52,-21,-74,9,-36,-121,-26,61,6,-32,103,-123,-77,98,124,49,-92,0,-42}), 6));
            payload.put("capsules", cleaned);
            return root.toString();
        } catch (Throwable ignored) {
            return jsonText;
        }
    }

    public String getVerifiedConfigJson() {
        synchronized (lock) {
            return ensureBuiltInCapsulesMerged(activeConfigJson);
        }
    }

    public void refreshConfigAsync(final Runnable onComplete) {
        executor.execute(() -> {
            refreshConfigSync();
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    public boolean refreshConfigSync() {
        try {
            if (!NativeGuard.isSessionActive()) {
                return false;
            }
            String configUrl = NativeGuard.getConfigUrl();
            String sigUrl = NativeGuard.getSigUrl();
            if (configUrl == null || configUrl.isEmpty() || sigUrl == null || sigUrl.isEmpty()) {
                return false;
            }
            long ts = System.currentTimeMillis();
            byte[] configBytes = downloadBytes(configUrl + "?t=" + ts);
            byte[] sigTextBytes = downloadBytes(sigUrl + "?t=" + ts);
            if (configBytes == null || sigTextBytes == null || configBytes.length == 0 || sigTextBytes.length == 0) {
                rollbackToLastValid();
                return false;
            }

            String sigHex = new String(sigTextBytes, StandardCharsets.UTF_8).trim().replaceAll("\\s+", "");
            byte[] sigBytes = hexToBytes(sigHex);
            if (sigBytes == null || sigBytes.length != 64) {
                rollbackToLastValid();
                return false;
            }

            if (!verifyEd25519Signature(configBytes, sigBytes)) {
                rollbackToLastValid();
                return false;
            }

            String jsonText = new String(configBytes, StandardCharsets.UTF_8);
            int validationCode = validateConfigJson(jsonText);
            if (validationCode == 1) {
                updateRequired = true;
                rollbackToLastValid();
                return false;
            }
            if (validationCode != 0) {
                rollbackToLastValid();
                return false;
            }

            updateRequired = false;
            synchronized (lock) {
                String previous = activeConfigJson;
                SharedPreferences.Editor ed = prefs.edit();
                if (previous != null && !previous.isEmpty()) {
                    ed.putString(KEY_BACKUP_JSON, previous);
                }
                ed.putString(KEY_ACTIVE_JSON, jsonText);
                ed.apply();
                activeConfigJson = jsonText;
            }
            applyPayloadDefaults(jsonText);
            return true;
        } catch (Throwable t) {
            rollbackToLastValid();
            return false;
        }
    }

    private void rollbackToLastValid() {
        synchronized (lock) {
            if (activeConfigJson != null && validateConfigJson(activeConfigJson) == 0) {
                return;
            }
            String backup = prefs.getString(KEY_BACKUP_JSON, null);
            if (backup != null && validateConfigJson(backup) == 0) {
                activeConfigJson = backup;
                prefs.edit().putString(KEY_ACTIVE_JSON, backup).apply();
            }
        }
    }

    private void applyPayloadDefaults(String jsonText) {
        try {
            JSONObject root = new JSONObject(jsonText);
            JSONObject payload = root.optJSONObject("payload");
            if (payload == null) {
                return;
            }
            int maxFps = payload.optInt("max_fps", DEFAULT_MAX_FPS);
            boolean voiceEnabled = payload.optBoolean("voice_enabled", DEFAULT_VOICE_ENABLED);
            applyConfig("max_fps", String.valueOf(maxFps));
            applyConfig("voice_enabled", String.valueOf(voiceEnabled));
        } catch (Throwable ignored) {
        }
    }

    public boolean applyConfig(String key, String value) {
        if (key == null || value == null) {
            return false;
        }
        String k = key.trim();
        if ("max_fps".equals(k)) {
            try {
                int fps = Integer.parseInt(value.trim());
                if (fps < 30 || fps > 240) {
                    fps = DEFAULT_MAX_FPS;
                }
                prefs.edit().putInt(KEY_PARAM_PREFIX + k, fps).apply();
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if ("voice_enabled".equals(k)) {
            boolean enabled = "true".equalsIgnoreCase(value.trim()) || "1".equals(value.trim());
            prefs.edit().putBoolean(KEY_PARAM_PREFIX + k, enabled).apply();
            return true;
        }
        return false;
    }

    public Capsule getCapsuleById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        String jsonText = getVerifiedConfigJson();
        if (jsonText == null || jsonText.isEmpty()) {
            return null;
        }
        List<Capsule> list = parseCapsules(jsonText);
        for (Capsule c : list) {
            if (id.equals(c.id)) {
                return c;
            }
        }
        return null;
    }

    public List<Capsule> parseCapsules(String jsonText) {
        List<Capsule> result = new ArrayList<>();
        if (jsonText == null || jsonText.isEmpty()) {
            return result;
        }
        try {
            JSONObject root = new JSONObject(jsonText);
            JSONObject payload = root.optJSONObject("payload");
            if (payload == null) {
                return result;
            }
            JSONArray arr = payload.optJSONArray("capsules");
            if (arr == null) {
                return result;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString("id", "").trim();
                String label = obj.optString("label", "").trim();
                if (id.isEmpty() || label.isEmpty()) {
                    continue;
                }
                String badge = obj.optString("badge", "").trim();
                String description = obj.optString("description", "").trim();
                boolean enabled = obj.optBoolean("enabled", true);
                boolean confirm = obj.optBoolean("confirm", false);
                String requires = obj.optString("requires", "shizuku").trim();
                int order = obj.optInt("order", i + 1);
                String section = obj.optString("section", "aim_profiles").trim();
                if (section.isEmpty()) {
                    section = "aim_profiles";
                }
                JSONArray cmdArr = obj.optJSONArray("commands");
                List<String> cmds = new ArrayList<>();
                if (cmdArr != null) {
                    for (int j = 0; j < cmdArr.length(); j++) {
                        String c = cmdArr.optString(j, "").trim();
                        if (!c.isEmpty()) {
                            cmds.add(c);
                        }
                    }
                }
                if (!validateCapsuleCommands(cmds)) {
                    continue;
                }
                result.add(new Capsule(id, label, badge, description, enabled, confirm, requires, order, section, cmds));
            }
            Collections.sort(result, new Comparator<Capsule>() {
                @Override
                public int compare(Capsule a, Capsule b) {
                    return Integer.compare(a.order, b.order);
                }
            });
        } catch (Throwable ignored) {
        }
        return result;
    }

    public int validateConfigJson(String jsonText) {
        if (jsonText == null || jsonText.trim().isEmpty()) {
            return -1;
        }
        try {
            JSONObject root = new JSONObject(jsonText);
            if (!root.has("version") || !root.has("schema_version") || !root.has("payload")) {
                return -1;
            }
            int version = root.getInt("version");
            int schemaVersion = root.getInt("schema_version");
            if (version < 1) {
                return -1;
            }
            if (schemaVersion > SUPPORTED_SCHEMA_VERSION) {
                return 1;
            }
            if (schemaVersion < 1) {
                return -1;
            }
            JSONObject payload = root.getJSONObject("payload");
            if (payload.has("max_fps")) {
                int fps = payload.getInt("max_fps");
                if (fps < 30 || fps > 240) {
                    return -1;
                }
            }
            JSONArray capsules = payload.getJSONArray("capsules");
            if (capsules.length() > 50) {
                return -1;
            }
            for (int i = 0; i < capsules.length(); i++) {
                JSONObject cap = capsules.getJSONObject(i);
                String id = cap.optString("id", "").trim();
                String label = cap.optString("label", "").trim();
                if (id.isEmpty() || label.isEmpty()) {
                    return -1;
                }
                JSONArray cmds = cap.getJSONArray("commands");
                List<String> cmdList = new ArrayList<>();
                for (int j = 0; j < cmds.length(); j++) {
                    cmdList.add(cmds.getString(j));
                }
                if (!validateCapsuleCommands(cmdList)) {
                    return -1;
                }
            }
            return 0;
        } catch (Throwable t) {
            return -1;
        }
    }

    public static boolean validateCapsuleCommands(List<String> commands) {
        if (commands == null || commands.isEmpty() || commands.size() > MAX_COMMANDS_PER_CAPSULE) {
            return false;
        }
        for (String cmd : commands) {
            if (!validateCommand(cmd)) {
                return false;
            }
        }
        return true;
    }

    public static boolean validateCommand(String rawCommand) {
        if (rawCommand == null) {
            return false;
        }
        String cmd = rawCommand.trim();
        if (cmd.isEmpty() || cmd.length() > MAX_COMMAND_LENGTH) {
            return false;
        }
        boolean whitelisted = false;
        for (String prefix : ALLOWED_PREFIXES) {
            if (cmd.startsWith(prefix)) {
                whitelisted = true;
                break;
            }
        }
        if (!whitelisted) {
            return false;
        }
        String lower = cmd.toLowerCase(Locale.US);
        for (String bad : FORBIDDEN_SUBSTRINGS) {
            if (lower.contains(bad)) {
                return false;
            }
        }
        if (FORBIDDEN_WORDS.matcher(cmd).find()) {
            return false;
        }
        return true;
    }

    private boolean verifyEd25519Signature(byte[] data, byte[] signature) {
        try {
            byte[] rawPubKey = extractRawEd25519PublicKey(NativeGuard.getPublicKey());
            if (rawPubKey == null || rawPubKey.length != 32) {
                return false;
            }
            Ed25519PublicKeyParameters pubParams = new Ed25519PublicKeyParameters(rawPubKey, 0);
            Ed25519Signer verifier = new Ed25519Signer();
            verifier.init(false, pubParams);
            verifier.update(data, 0, data.length);
            return verifier.verifySignature(signature);
        } catch (Throwable t) {
            return false;
        }
    }

    private static byte[] extractRawEd25519PublicKey(String pemOrBase64) {
        if (pemOrBase64 == null) {
            return null;
        }
        String cleaned = pemOrBase64
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s+", "");
        if (cleaned.isEmpty() || cleaned.contains("REPLACE_WITH")) {
            return null;
        }
        if (cleaned.length() == 64 && cleaned.matches("^[0-9a-fA-F]+$")) {
            return hexToBytes(cleaned);
        }
        byte[] der = Base64.decode(cleaned, Base64.DEFAULT);
        if (der.length == 32) {
            return der;
        }
        if (der.length == 44) {
            byte[] raw = new byte[32];
            System.arraycopy(der, 12, raw, 0, 32);
            return raw;
        }
        return null;
    }

    private static byte[] downloadBytes(String urlStr) {
        HttpURLConnection conn = null;
        try {
            NetSecurityGuard.assertNetworkClean(TeleportApp.getInstance());
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            if (conn instanceof javax.net.ssl.HttpsURLConnection) {
                NetSecurityGuard.hardenHttpsConnection((javax.net.ssl.HttpsURLConnection) conn);
            }
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate");
            conn.setRequestProperty("Pragma", "no-cache");
            int code = conn.getResponseCode();
            if (code != 200) {
                return null;
            }
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > 512 * 1024) {
                        return null;
                    }
                    bos.write(buf, 0, n);
                }
                return bos.toByteArray();
            }
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static byte[] hexToBytes(String hex) {
        if (hex == null || (hex.length() % 2) != 0) {
            return null;
        }
        int len = hex.length() / 2;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            out[i] = (byte) ((hi << 4) + lo);
        }
        return out;
    }
}
