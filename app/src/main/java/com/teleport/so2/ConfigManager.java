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

    private static final String PREFS_NAME = StrVault.d(20099, new byte[]{17,-4,-127,-64,-72,94,83,85,-29,-127,83,-120,-103,-38,5,57,-37,-36,32,100,-69,47,-62});
    private static final String KEY_ACTIVE_JSON = StrVault.d(23682, new byte[]{-116,-128,-7,89,-120,-108,70,-120,-46,126,25,90,97,-127,91,-83,-72,-105});
    private static final String KEY_BACKUP_JSON = StrVault.d(27265, new byte[]{55,53,124,65,115,26,3,-2,113,-55,68,-114,-11,-118,-39,4,24,-71});
    private static final String KEY_PARAM_PREFIX = StrVault.d(30848, new byte[]{-98,-12,-57,93,-86,89});

    private static final String[] ALLOWED_PREFIXES = new String[] {
            StrVault.d(34431, new byte[]{-88,-22,72,-4,87,-74,4,-70,-3,6,1,-64,-6}),
            StrVault.d(38014, new byte[]{-101,103,-44,10}),
            StrVault.d(41597, new byte[]{91,76,88}),
            StrVault.d(45180, new byte[]{-70,88,-37,-126,-63,90,78,77}),
            StrVault.d(48763, new byte[]{126,-35,38,35,12,-125,77,-24,-85,-102,45,94,87,-26})
    };

    private static final String[] FORBIDDEN_SUBSTRINGS = new String[] {
            ";", StrVault.d(52346, new byte[]{-45,-1}), StrVault.d(55929, new byte[]{-48,-58}), "|", "`", StrVault.d(59512, new byte[]{-14,-16}), "\n", "\r", ">", "<",
            StrVault.d(31339, new byte[]{-19,-75,-93,-70,-40,-88,-54,2,29,-21,24,94}), StrVault.d(34912, new byte[]{-50,-17,94,87,59,66,17,-83,3,-73}), StrVault.d(38485, new byte[]{-99,59,53,-88,-105,127,-67,-61,103,-72})
    };

    private static final Pattern FORBIDDEN_WORDS = Pattern.compile(
            StrVault.d(27766, new byte[]{-106,26,32,45,124,33,27,-22,39,-83,7,-125,-105,73,-13,-13,82,-33,14,-107,-78,87,96,47,-34,117,-71,-124,66,32,41,-22,77,-117,72,-12,31,48,97,104,-31,-85,54,-21,-47,96,99,-49,113,107,118,-58,16,-99,-121,46,22,-76,83,85,-16,81,-128,-24,22,-110,68,121,-38,-11,-53,34,-119,105,67,70,34,45,41,79,-73,83,80}),
            Pattern.CASE_INSENSITIVE
    );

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
        cmds.put(StrVault.d(5095, new byte[]{71,7,-74,98,-107,-22,-88,125,21,-106,-2,-56,51,68,-75,77,-123,-42,-53,51,75,79,-79,52,-7,56,30,-32,81,-114,52,58,-75,105,-17}));
        cmds.put(StrVault.d(8678, new byte[]{-44,-118,74,-12,-48,-121,-93,-15,-4,91,45,-98,-115,-16,-22,126,67,39,74,-6,122,-56,88,97,108,37,4,106,123,27,-13,-79,-105,18,-55,109,-74,18,-88,41,121,94,-75,73,125,25,-88}));
        cmds.put(StrVault.d(12261, new byte[]{105,-47,70,-118,30,-67,-111,58,-49,-107,124,-119,7,-93,-44,46,11,6,-126,-32,-113,76,-42,-93,-45,-76,47,-47,-86,41,-105,96,116,-28,-52,-57,88,64,125,-66,104,7,-37,38,-20,-49,78,66,-70,72,-127,-79,55,-125,84,45,55,-18,-32}));
        cmds.put(StrVault.d(15844, new byte[]{-21,-125,50,-35,-32,115,-50,-5,-62,-100,32,-59,-126,41,18,-118,113,-69,-58,-55,-101,34,127,-115,114,-90,-88,45,-101,111,-72,-17,-46,-88,20,-29,48,-58,95,-30,43,56,9,119,-69}));
        cmds.put(StrVault.d(19427, new byte[]{117,-74,70,-72,-40,39,-28,-106,100,-112,-25,-24,97,49,-10,-120,44,-95,-52,77,40,80,-90,125,83,-112,-38,82,-95,-65,60,38,-106,-11,28,-17,-1,24,47,-71,76,-54}));
        cmds.put(StrVault.d(23010, new byte[]{-93,115,50,111,-59,21,-57,-105,-35,-68,-44,-90,-120,8,-99,-117,-86,-88,24,100,89,124,-34,95,100,-85,-112,127,26,-85,11,-89,-88,120,123,-15,-56,75,104,-61,-121,-24,36}));
        cmds.put(StrVault.d(26593, new byte[]{-74,45,-90,-1,-67,-13,-94,-85,78,-93,104,60,-68,-12,88,-31,5,82,50,-74,17,78,-46,87,-127,27,-2,55,-34,-111,-123,-67,-84,-51,-1,-66,-14,124,24,106,120,107,-5,-14,-59,-116}));
        cmds.put(StrVault.d(30176, new byte[]{1,92,-118,-33,-19,-74,105,-22,91,30,83,-50,-80,88,80,-117,-102,-56,-40,-65,-95,118,55,49,-50,-128,99,-39,35,37,9}));
        cmds.put(StrVault.d(33759, new byte[]{38,41,-79,-115,-120,105,-123,-84,-53,-33,124,120,114,-11,-58,-97,98,50,124,120,-72,-56,-81,117,85,-97,3,77,-47,-49,-40,-70,-105,114,124,40,-12,-6,47,40,-8,126,80,16,-24,92}));
        cmds.put(StrVault.d(37342, new byte[]{-11,24,-118,77,-30,19,-122,-34,-74,98,40,78,-6,-5,-87,-88,52,-76,110,-58,54,12,-27,-27,-20,-10,-128,-64,-43,-12,-57,46,74,-99,-68,-46,54,-48,85,92,61,-8,37,20,62,34,-90,-84,25,-106}));
        cmds.put(StrVault.d(40925, new byte[]{55,108,-74,100,104,84,43,-11,25,73,121,-60,89,-71,-53,-28,-127,-70,-124,17,35,121,34,-48,93,-75,-104,-112,-27,33,87,38,48,9,-95,-53,-65,-18,-100,-128,-8,10,86,-53,113,0,-65}));
        cmds.put(StrVault.d(44508, new byte[]{104,-19,98,114,-2,32,-91,116,72,-17,-46,118,35,-69,93,-128,102,-32,101,77,101,36,-58,72,-22,-31,27,1,-17,-99,-10,-35,-53,52,-29,78,7,-70,66,-37,-12,-111,-44,2,32}));
        cmds.put(StrVault.d(48091, new byte[]{72,80,-33,47,-91,32,-79,5,-123,-69,115,-55,47,17,9,-60,-44,-49,-5,-40,13,99,127,67,116,11,42,-116,-125,-15,116,-21,-21,9,-115,69,30,-35,-93,14,-62,71,-101,-108,-59,-90,-119,37,-124,75,-94,-69,79,68,-3,-59,34,-110,-102,4}));
        cmds.put(StrVault.d(51674, new byte[]{-53,-44,49,41,-39,77,-54,68,-48,122,108,-57,-74,1,39,-45,-81,-127,36,-55,46,110,121,-106,-120,-62,70,-31,28,-112,5,-118,57,112,43,52,-98,-20,-46,-74,-102,70,-87,-74,-68,17,36,-17,30,-33,-49,-62,60,64,-27,29,-23,95,126,-81,4,-37,-67,-57,-103}));
        return cmds;
    }

    private static JSONObject buildInjectCapsule(String id, String label, String badge, String desc, int order) throws Exception {
        JSONObject cap = new JSONObject();
        cap.put(StrVault.d(55257, new byte[]{39,-122}), id);
        cap.put(StrVault.d(58840, new byte[]{-44,-110,85,-28,-110}), label);
        cap.put(StrVault.d(4423, new byte[]{76,34,-5,-20,-31}), badge);
        cap.put(StrVault.d(8006, new byte[]{-51,-2,-66,115,27,-9,65,16,-105,73,13}), desc);
        cap.put(StrVault.d(11589, new byte[]{13,-90,-102,-72,-25,-9,-19}), true);
        cap.put(StrVault.d(15172, new byte[]{-107,-70,43,-58,104,-111,91}), false);
        cap.put(StrVault.d(18755, new byte[]{-14,-54,50,101,125,-94,23,124}), StrVault.d(22338, new byte[]{-71,46,-96,-48,73,95,-12}));
        cap.put(StrVault.d(25921, new byte[]{72,-45,91,-118,-50}), order);
        cap.put(StrVault.d(29504, new byte[]{27,37,50,7,101,42,49}), StrVault.d(33087, new byte[]{-96,69,-99,77,92,-29,16,52,18,15,-15,14}));
        cap.put(StrVault.d(36670, new byte[]{50,54,-15,-104,49,101,-8,-47}), buildLowLatencyInjectCommands());
        return cap;
    }

    private static String ensureBuiltInCapsulesMerged(String jsonText) {
        try {
            JSONObject root = (jsonText != null && !jsonText.trim().isEmpty())
                    ? new JSONObject(jsonText)
                    : new JSONObject();
            JSONObject payload = root.optJSONObject(StrVault.d(40253, new byte[]{108,-8,-11,49,-88,-119,5}));
            if (payload == null) {
                payload = new JSONObject();
                root.put(StrVault.d(43836, new byte[]{-53,9,9,105,-74,65,102}), payload);
            }
            JSONArray cleaned = new JSONArray();
            cleaned.put(buildInjectCapsule(
                    StrVault.d(47419, new byte[]{-39,-75,-63,47,85,38,20,28,-55,80,118,97,-83}),
                    StrVault.d(51002, new byte[]{18,64,-34,0,-13,2,109,12,-14,71,-84,49,-83,-117,104,71,-10,17,67,99,126,-53,-106,-119,-17,-106,-44,-117,-57,-38,112,66,13,40,-112,100,125,-50,-16,34,-16,34,107,116,-55,28,89}),
                    StrVault.d(54585, new byte[]{127,52,48,66,100,94,80,73,115,-76,-66,-122,49,65,30,-65,-109,-6,-10,-82,90,10,30,-55,56,-79,104,-114,20,75,-11,-47,-30,-52,101,0,10,31,9,115,81,-121,63,-39,44,-35,106,101,65,-17,-48,68,2,-64,65,-44,92,-120,15,-26,10,-85,-59,-57,-24,98,-79,-43,89,95,48,78,55,-29}),
                    StrVault.d(58168, new byte[]{32,-89,-100,-103,-63,92,110,-120,32,62,-111,-90,-13,54,21,121,113,83,-119,101,-25,49,102,-65,60,-100,53,95,38,-33,-44,-102,70,106,23,-115,78,79,-59,-11,-44,-114,-111,79,-18,99,-35,7,64,-126,-86,25,-25,115,63,56,-18,-47,-103,-69,93,-119,22,-113,45,-74,-13,10,68,111,3,-40,125,13,-119,28,32,4,91,32,-11,-27,106,53,102,123,66,60,67,-65,17,107,33,-26,-56,-112,3,29,72,-17,79,112,-24,103,-76,97,-73,39,-113,-38,44,96,-77,-63,90,42,51,-10,29,88,-25,-100,61,-47,120,17,123,-79,-33,-116,-82,-122,-6,-122,-71,-46,-88,35,-3,-83,-123,74,114,100,-57,-49,96,6,-126,-107,-84,-32,61,99,-16,43,-46,-97,-29,10,40,-11,54,-127,26,-115,3,-16,97,-24,115,-70,-57,-48,-111,107,-65,48,-23,47,127,9,101,58,25,22,33,61,9,67,-38,4,-9,-97,-86,45,-29,13,-94,-25,92,-56,-5,-38,86,22,95,126,-14,34,-2,71,73,15,-41,-107,9,26,-125,89,69,2,69,119,53,-71,88,-74,127,-119,-124,64,-112,63,-12,66,0,18,-120,29,-74,115,65,-13,18,-102,50,-101,25,111,101,-118,-110,-86,-81,-21}),
                    1
            ));
            cleaned.put(buildInjectCapsule(
                    StrVault.d(3751, new byte[]{-62,-94,-122,-115,40,79,91,25,-35,118,120,94}),
                    StrVault.d(7334, new byte[]{119,-81,124,-28,98,-8,73,-27,54,-38,8,-96,25,-42,-66,-93,108,-48,16,59,-72,42,-103,-43,101,89,-71,93,62,-46,1,101,95,69,-44,-24,-99,0,93,-28}),
                    StrVault.d(10917, new byte[]{36,126,-90,91,-115,-12,-57,-82,7,-127,-7,45,9,-16,-23,-21,-22,-6,-49,5,-36,-77,14,27,52,-33,-100,14,-93,101,-86,74,-23,104,52,-46,38,124,32,44,11,26,-58,49,-74,16,123,47,25,58,-1,-13,94,36,-49,-3}),
                    StrVault.d(14500, new byte[]{-42,98,74,75,126,44,-113,60,24,7,103,115,51,-123,-114,101,93,-12,-101,-119,38,-99,88,-120,-33,-96,-118,2,117,-71,-21,-100,6,14,-2,-98,-104,24,60,84,18,113,-113,-27,47,46,-97,-10,-2,14,86,81,-41,74,-67,-125,-114,118,-48,-116,69,61,-11,-127,57,29,40,-107,15,123,-112,85,-10,25,-98,-104,-17,29,48,-88,89,55,-108,126,-116,67,-68,-57,-100,-75,57,-45,-4,-99,83,21,-79,89,96,-76,-69,-94,63,2,106,-113,-109,82,58,-34,-110,122,-77,56,16,21,-53,-96,14,51,-44,78,19,21,-69,111,72,125,-8,-17,8,7,68,88,-48,-84,-34,-98,-38,90,4,7,-123,-85,-56,-113,31,70,29,-99,76,13,46,-77,26,115,-4,2,112,86,75,-128,16,-31,36,-9,62,-75,-53,-124,-126,46,29,-4,-83,-125,-107,-43,50,88,-16,-39,-103,21,-57,-124,-32,69,22,-106,92,-58,82,-78,-34,80,120,58,113,126,24,-11,11,-113,-57,-11,73,72,-64,0,113,-30,-102,-54,-8}),
                    1
            ));
            cleaned.put(buildInjectCapsule(
                    StrVault.d(18083, new byte[]{79,41,-3,-106,82,-94,-127,0,115,87,-91,-2,-125,-126,-112}),
                    StrVault.d(21666, new byte[]{-71,-106,100,110,-111,-118,76,-57,44,-32,30,117,25,-90,-123,-76,8,52,5,45,82,103,-113,-109,-83,114,75,-38,50,-100,-66,-118,32,38,-109,-86,55,72,-124,70,8}),
                    StrVault.d(25249, new byte[]{7,-64,30,33,-54,70,-107,-63,-65,104,-80,106,-86,72,-11,79,53,36,-101,-56,96,39,77,19,120,33,-5,98,48,74,88,-25,-98,83,40,18,-77,110,-110,-89,-122,32,-106,22,-92,-48,126,68,-10,-20,58,-29,44,-66,2,112,72,58,-34,97,-65,-21,-1,90,5,-115,114,83,7,120}),
                    StrVault.d(28832, new byte[]{111,-103,74,105,-42,102,-101,-78,-4,-15,62,36,-18,89,-127,95,-6,77,8,-24,110,-60,-124,-115,120,86,47,31,-109,-72,52,-20,-95,36,-47,-91,-80,1,-116,109,67,-94,-112,33,64,19,122,50,119,26,100,-127,92,107,-79,-73,-96,39,122,59,-107,11,91,113,-127,-81,84,-114,55,24,119,-37,83,38,-5,98,-39,26,122,42,113,-69,99,-118,61,67,-109,93,-107,115,60,63,-12,-104,38,76,103,-87,10,48,107,59,28,-54,116,-65,53,31,52,6,44,104,-99,17,96,-109,102,-109,-102,5,-102,44,-84,-38,51,-114,73,-92,50,78,49,49,-11,94,119,-39,-89,17,-53,-28,-110,63,-2,32,52,23,41,21,35,101,34,118,81,92,32,-28,-52,-72,76,-92,65,121,50,30,-99,81,92,-84,-91,36,-115,-7,-89,-86,102,124,-112,-21,23,48,-82,-17,75,69,0,45,56,-74,-75,30,-30,46,40,-15,-106,38,-113,9,-22,99,-75,-25,-66,27,33,7,46,57,-83,-12,-41,78,72,-54,-33,-7,120,88,-96,51,-116,-99,-49,-40,-87,16,58,34}),
                    2
            ));
            cleaned.put(buildInjectCapsule(
                    StrVault.d(32415, new byte[]{126,91,-94,-27,95,21,-123,26,117,-93}),
                    StrVault.d(35998, new byte[]{-49,-107,65,-45,-47,36,-42,-89,-104,-55,-127,-59,7,100,122,5,50,-112,-89,-63,-73,49,85,102,105,-106,-8,-69,29,61,72,-15,-78,-8,-85,-109,-7}),
                    StrVault.d(39581, new byte[]{-82,26,69,-8,7,80,-36,81,-28,32,-36,-93,40,118,-91,112,-127,-4,-44,-128,104,-106,-9,-114,-59,-10,-69,-5,-75,-86,-96,-55,63,66,-68,-71,-126,126,-71,32,-78,91,95,-80,51,-63,-46,-77}),
                    StrVault.d(43164, new byte[]{97,43,119,-35,49,43,-110,-60,61,-10,47,37,-95,39,9,-83,59,-104,-110,-103,105,-103,41,109,-32,57,69,-114,-15,91,73,-104,89,-111,122,68,-80,88,-37,-25,-62,94,43,60,-76,89,11,-40,-63,-88,-21,-111,-14,76,56,43,-54,61,16,8,-48,-1,45,-120,72,10,-19,-65,85,87,-61,57,79,127,43,-35,-83,-105,-7,102,46,-17,124,121,-47,116,-81,-91,-24,13,-106,-122,-105,-57,55,-87,-74,4,-68,-23,90,-38,49,85,19,101,64,16,-44,-55,-60,24,-33,-82,72,-90,-67,-14,115,-89,-75,60,54,87,-110,7,37,-123,-69,-3,94,11,-74,66,29,49,116,30,71,-63,-59,23,-41,-5,7,14,-56,-101,-45,-1,-68,-45,-80,-81,60,-67,56,-34,-86,74,-41,51,-127,-70,88,116,-46,120,56,9,88,52,-84,-39,-1,117,72,82,5,-35,25,96,22,-34,-4,-79,93,-85,92,-26,-110,77,23,10,-95,-94,74,115,52,-27,53,101,126,8,-128,110,-65,80,-80,116,31,-106,4}),
                    3
            ));
            cleaned.put(buildInjectCapsule(
                    StrVault.d(46747, new byte[]{100,82,118,-16,-79,105,106,-35,17}),
                    StrVault.d(50330, new byte[]{56,-20,113,-128,-20,69,29,17,-127,-49,-38,-110,41,-83,-89,-96,13,-3,-60,-115,110,80,-10,-28,117,-41,-14,109,37,-94,74}),
                    StrVault.d(53913, new byte[]{-31,120,-83,102,44,16,80,18,-81,-39,-25,-68,101,13,125,-85,-35,21,-101,89,40,92,38,-26,-58,-10,89,90,94,-84,-101,-85,-117,-59,-8,-56,-48,-103,113,-23,41,56,50,18,-84,91,91,115,-87,-13,-43,112,2,14,-55,73,-22,93,-122,-105,48}),
                    StrVault.d(57496, new byte[]{54,-79,106,125,-31,-114,-13,-55,-22,-24,-32,-52,-113,36,26,-87,-47,20,-1,29,21,-17,-11,2,-55,112,33,-47,-54,78,-29,-4,44,16,-94,-109,-54,-67,110,-128,-59,19,50,-53,25,72,92,17,-107,14,100,-124,95,2,25,94,-83,-32,110,-103,-115,-82,-102,17,119,-39,-92,-54,-63,-66,92,-117,103,-21,88,72,-125,-73,25,91,86,-41,69,38,-28,20,-5,-64,-66,52,-52,21,117,-120,28,96,91,34,41,109,-81,-126,27,-75,-101,126,-42,14,49,9,-83,10,-65,40,45,114,-45,-78,6,-26,49,101,-12,-50,-33,-79,32,92,-90,-64,-123,3,72,-15,-79,-80,44,94,33,116,-119,12,-21,78,10,22,1,9,119,13,41,-47,26,-33,49,-81,6,108,-16,6,-50,84,-5,-13,23,-36,72,-73,103,-124,-34,22,-115,32,-108,-58,-101,88,76,-120,20,-39,-119,105,-42,6,58,-116,-112,-82,-81,-18,64,-55}),
                    4
            ));
            payload.put(StrVault.d(61079, new byte[]{-78,51,121,-74,-37,35,-112,-91}), cleaned);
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
            byte[] configBytes = downloadBytes(configUrl + StrVault.d(6662, new byte[]{44,-78,-104}) + ts);
            byte[] sigTextBytes = downloadBytes(sigUrl + StrVault.d(10245, new byte[]{-39,81,-126}) + ts);
            if (configBytes == null || sigTextBytes == null || configBytes.length == 0 || sigTextBytes.length == 0) {
                rollbackToLastValid();
                return false;
            }

            String sigHex = new String(sigTextBytes, StandardCharsets.UTF_8).trim().replaceAll(StrVault.d(13828, new byte[]{-104,-17,126}), "");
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
            JSONObject payload = root.optJSONObject(StrVault.d(17411, new byte[]{-62,57,102,-83,-108,-12,98}));
            if (payload == null) {
                return;
            }
            int maxFps = payload.optInt(StrVault.d(20994, new byte[]{37,-40,-95,-50,-128,4,-26}), DEFAULT_MAX_FPS);
            boolean voiceEnabled = payload.optBoolean(StrVault.d(24577, new byte[]{107,21,-90,62,51,103,9,-11,99,62,21,31,-98}), DEFAULT_VOICE_ENABLED);
            applyConfig(StrVault.d(28160, new byte[]{55,-14,-115,-79,-92,-16,32}), String.valueOf(maxFps));
            applyConfig(StrVault.d(31743, new byte[]{38,-22,-23,72,-65,-107,10,9,-12,5,100,43,39}), String.valueOf(voiceEnabled));
        } catch (Throwable ignored) {
        }
    }

    public boolean applyConfig(String key, String value) {
        if (key == null || value == null) {
            return false;
        }
        String k = key.trim();
        if (StrVault.d(35326, new byte[]{-74,-108,16,-116,24,75,107}).equals(k)) {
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
        if (StrVault.d(38909, new byte[]{-8,-95,37,-107,-77,-118,92,-56,89,-24,-10,43,-106}).equals(k)) {
            boolean enabled = StrVault.d(42492, new byte[]{28,37,-35,29}).equalsIgnoreCase(value.trim()) || "1".equals(value.trim());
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
            JSONObject payload = root.optJSONObject(StrVault.d(46075, new byte[]{118,108,-55,64,28,-91,-106}));
            if (payload == null) {
                return result;
            }
            JSONArray arr = payload.optJSONArray(StrVault.d(49658, new byte[]{-53,37,-56,37,-96,-47,-80,120}));
            if (arr == null) {
                return result;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString(StrVault.d(53241, new byte[]{24,27}), "").trim();
                String label = obj.optString(StrVault.d(56824, new byte[]{30,-73,18,-126,2}), "").trim();
                if (id.isEmpty() || label.isEmpty()) {
                    continue;
                }
                String badge = obj.optString(StrVault.d(60407, new byte[]{-117,55,3,62,69}), "").trim();
                String description = obj.optString(StrVault.d(5990, new byte[]{-10,67,-63,-26,78,-58,64,-28,1,-70,98}), "").trim();
                boolean enabled = obj.optBoolean(StrVault.d(9573, new byte[]{-98,67,11,-62,-124,-47,97}), true);
                boolean confirm = obj.optBoolean(StrVault.d(13156, new byte[]{-101,-41,64,0,24,6,103}), false);
                String requires = obj.optString(StrVault.d(16739, new byte[]{61,33,68,-1,-56,-7,-45,64}), StrVault.d(20322, new byte[]{-13,73,-86,126,126,-67,8})).trim();
                int order = obj.optInt(StrVault.d(23905, new byte[]{-71,56,9,-97,35}), i + 1);
                String section = obj.optString(StrVault.d(27488, new byte[]{114,10,12,-115,-43,-87,-120}), StrVault.d(31071, new byte[]{87,92,120,-76,94,83,-7,56,-26,-100,-8,77})).trim();
                if (section.isEmpty()) {
                    section = StrVault.d(34654, new byte[]{-84,61,102,100,-126,-34,106,17,60,16,-49,7});
                }
                JSONArray cmdArr = obj.optJSONArray(StrVault.d(38237, new byte[]{63,16,124,82,-49,126,20,-50}));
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
            if (!root.has(StrVault.d(41820, new byte[]{28,-45,-63,63,102,118,-119})) || !root.has(StrVault.d(45403, new byte[]{-1,33,57,-104,-78,83,22,-42,-114,-87,-69,-53,39,-20})) || !root.has(StrVault.d(48986, new byte[]{90,-94,106,74,118,7,74}))) {
                return -1;
            }
            int version = root.getInt(StrVault.d(52569, new byte[]{-59,21,59,-93,-81,-66,-83}));
            int schemaVersion = root.getInt(StrVault.d(56152, new byte[]{19,-51,39,87,-89,58,80,24,-83,-55,-85,-75,-98,49}));
            if (version < 1) {
                return -1;
            }
            if (schemaVersion > SUPPORTED_SCHEMA_VERSION) {
                return 1;
            }
            if (schemaVersion < 1) {
                return -1;
            }
            JSONObject payload = root.getJSONObject(StrVault.d(59735, new byte[]{-125,-34,-119,38,59,-63,57}));
            if (payload.has(StrVault.d(5318, new byte[]{-72,-4,-119,42,18,37,-74}))) {
                int fps = payload.getInt(StrVault.d(8901, new byte[]{-48,-21,-69,-42,10,39,83}));
                if (fps < 30 || fps > 240) {
                    return -1;
                }
            }
            JSONArray capsules = payload.getJSONArray(StrVault.d(12484, new byte[]{-35,-103,37,-55,-20,69,-78,56}));
            if (capsules.length() > 50) {
                return -1;
            }
            for (int i = 0; i < capsules.length(); i++) {
                JSONObject cap = capsules.getJSONObject(i);
                String id = cap.optString(StrVault.d(16067, new byte[]{60,-115}), "").trim();
                String label = cap.optString(StrVault.d(19650, new byte[]{-106,-19,-92,-39,91}), "").trim();
                if (id.isEmpty() || label.isEmpty()) {
                    return -1;
                }
                JSONArray cmds = cap.getJSONArray(StrVault.d(23233, new byte[]{68,-112,-1,-97,61,-117,112,-5}));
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
                .replace(StrVault.d(26816, new byte[]{46,14,44,69,-95,18,-74,-5,-75,-55,-14,123,61,5,-27,62,105,119,-72,49,5,8,56,24,-98,92}), "")
                .replace(StrVault.d(30399, new byte[]{123,-24,-103,37,53,-90,-92,93,-36,44,-75,89,21,108,97,65,-46,-119,11,-74,-17,-88,104,95}), "")
                .replaceAll(StrVault.d(33982, new byte[]{-99,83,-73}), "");
        if (cleaned.isEmpty() || cleaned.contains(StrVault.d(37565, new byte[]{23,-34,-84,-20,49,9,100,116,121,-126,2,-57}))) {
            return null;
        }
        if (cleaned.length() == 64 && cleaned.matches(StrVault.d(41148, new byte[]{-108,-63,-16,-54,-103,62,-9,63,30,-13,115,26,-5,88}))) {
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
            conn.setRequestMethod(StrVault.d(44731, new byte[]{22,43,-33}));
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setUseCaches(false);
            conn.setRequestProperty(StrVault.d(48314, new byte[]{-79,2,-86,105,-14,-23,106,-10,84,82,54,52,-114}), StrVault.d(51897, new byte[]{-123,43,-94,46,-20,-116,108,91,109,125,43,104,-49,50,30,121,-59,77,93,106,-125,90,9,54,36,-22,-102,108,-118,-13,57,-89,-9,-22,-87}));
            conn.setRequestProperty(StrVault.d(55480, new byte[]{-25,35,0,98,6,36}), StrVault.d(59063, new byte[]{73,-28,-30,44,-49,69,-19,-101}));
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
