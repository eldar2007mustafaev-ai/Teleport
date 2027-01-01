package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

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
            StrVault.d(56862, new byte[]{92,58,51,14,85,-47,118,-3,127,28,-57,-110,-1,-35,55,28,44,90,-78,-62}),
            StrVault.m(871837818, new byte[]{38,85,-90,38,84,22,9,20,-103,-13,7,-6,70,119,42,73,-77,-92,89,76}),
            StrVault.m(1060268709, new byte[]{-125,54,-4,112,47,104,122,-103,116,-110,-57,56,-115,88,-1,-22,19,-56,10,78}),
            StrVault.k(1405681047, 349005728, new byte[]{-121,39,-56,-17,36,-38,-49,-116,84,-47,-3,-97,60,-120,-45,48,-47,8,5,92,-17,-69,-107}),
            StrVault.d(39533, new byte[]{26,77,-37,-103,-96,-84,116,25,68,-6,34,31,-50,-36,26,-111,48,107,-7,-68,67,126,-62}),
            StrVault.x(12661, new byte[]{67,125,98,111,-119,107,10,-119,-111,-12,-31,-58,-44,126,-57,48,4,73}, new byte[]{94,43,-28,-112,25,-25,-117,94,12,113,85,77,-115,59,-61,22,-19,-52}),
            StrVault.d(4622, new byte[]{-40,-23,62,0,-21,-44,-61,-1,-99,-36,23,-126,69,-51,-14,102,-67,-97,-65,88,-63,98,-96,63,-89,3}),
            StrVault.m(1905351443, new byte[]{-6,9,86,-76,-7,-19,2,-80,-31,-5,-71,110,-74,-43,33,-48,25,26,41,-42,-45,85,69,-55,101,4,36,96,-95,117,81}),
            StrVault.d(48411, new byte[]{-46,17,-59,-39,-73,-15,-89,-84,52}),
            StrVault.k(1029752951, 312602888, new byte[]{73,-48,-56,43,61,-60,70,127,54,-41,2,-46,111,-11,-41,-49,-45,5,-37}),
            StrVault.d(44992, new byte[]{121,117,-42,-17,-45,-54,-97,-94,-55,-40}),
            StrVault.x(23035, new byte[]{-21,-50,86,21,-118,-52,-88,94,-10,-117}, new byte[]{-103,-96,45,-28,104,-106,-44,-120,9,34})
    };

    private static final String[] FORBIDDEN_SUBSTRINGS = new String[] {
            StrVault.m(1822406723, new byte[]{-96}), StrVault.d(52346, new byte[]{-45,-1}), StrVault.d(55929, new byte[]{-48,-58}), "|", "`", StrVault.d(59512, new byte[]{-14,-16}), "$", "\"", "'", "\\", "\n", "\r", StrVault.m(702394875, new byte[]{-74}), StrVault.k(899149597, 1728338021, new byte[]{-121}),
            StrVault.d(31339, new byte[]{-19,-75,-93,-70,-40,-88,-54,2,29,-21,24,94}), StrVault.d(34912, new byte[]{-50,-17,94,87,59,66,17,-83,3,-73}), StrVault.d(38485, new byte[]{-99,59,53,-88,-105,127,-67,-61,103,-72}),
            StrVault.m(15910009, new byte[]{-47,17,-28,54,78,-46,-100,92,-49,-46,114,112,-114,103,-28,-124,-55,51,-101,96,-117}), StrVault.m(1527271890, new byte[]{88,35,-56,63,54,-16,34,-111,82,-18,38})
    };

    private static final Pattern FORBIDDEN_WORDS = Pattern.compile(
            StrVault.d(27766, new byte[]{-106,26,32,45,124,33,27,-22,39,-83,7,-125,-105,73,-13,-13,82,-33,14,-107,-78,87,96,47,-34,117,-71,-124,66,32,41,-22,77,-117,72,-12,31,48,97,104,-31,-85,54,-21,-47,96,99,-49,113,107,118,-58,16,-99,-121,46,22,-76,83,85,-16,81,-128,-24,22,-110,68,121,-38,-11,-53,34,-119,105,67,70,34,45,41,79,-73,83,80}),
            Pattern.CASE_INSENSITIVE
    );


    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Object lock = new Object();
    private volatile String activeConfigJson = null;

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


    private static JSONArray buildLowLatencyInjectCommands() {
        JSONArray cmds = new JSONArray();
        cmds.put(StrVault.d(5095, new byte[]{71,7,-74,98,-107,-22,-88,125,21,-106,-2,-56,51,68,-75,77,-123,-42,-53,51,75,79,-79,52,-7,56,30,-32,81,-114,52,58,-75,105,-17}));
        cmds.put(StrVault.d(8678, new byte[]{-44,-118,74,-12,-48,-121,-93,-15,-4,91,45,-98,-115,-16,-22,126,67,39,74,-6,122,-56,88,97,108,37,4,106,123,27,-13,-79,-105,18,-55,109,-74,18,-88,41,121,94,-75,73,125,25,-88}));
        cmds.put(StrVault.d(12261, new byte[]{105,-47,70,-118,30,-67,-111,58,-49,-107,124,-119,7,-93,-44,46,11,6,-126,-32,-113,76,-42,-93,-45,-76,47,-47,-86,41,-105,96,116,-28,-52,-57,88,64,125,-66,104,7,-37,38,-20,-49,78,66,-70,72,-127,-79,55,-125,84,45,55,-18,-32}));
        cmds.put("");
        cmds.put("");
        cmds.put(StrVault.d(23010, new byte[]{-93,115,50,111,-59,21,-57,-105,-35,-68,-44,-90,-120,8,-99,-117,-86,-88,24,100,89,124,-34,95,100,-85,-112,127,26,-85,11,-89,-88,120,123,-15,-56,75,104,-61,-121,-24,36}));
        cmds.put(StrVault.d(26593, new byte[]{-74,45,-90,-1,-67,-13,-94,-85,78,-93,104,60,-68,-12,88,-31,5,82,50,-74,17,78,-46,87,-127,27,-2,55,-34,-111,-123,-67,-84,-51,-1,-66,-14,124,24,106,120,107,-5,-14,-59,-116}));
        cmds.put(StrVault.d(30176, new byte[]{1,92,-118,-33,-19,-74,105,-22,91,30,83,-50,-80,88,80,-117,-102,-56,-40,-65,-95,118,55,49,-50,-128,99,-39,35,37,9}));
        cmds.put("");
        cmds.put("");
        cmds.put("");
        cmds.put("");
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
            cleaned.put(buildInjectCapsule("hyper_direct", "Телепорт · Кусковой", "SH · КУСКОВОЙ СРЫВ · 480 ГЦ · БЕЗ DPI", "Жёсткий кусковой отклик и рывки: обнуление AOSP/OEM фильтров, осей касания и touch_slop, impulse-трекер и Auto-Latch SF.", 1));
            cleaned.put(buildInjectCapsule("derganniy", "Дёрганный · Резкий", "SH · IMPULSE · 480 ГЦ · БЕЗ DPI", "Резкий старт и мгновенный стоп под AWM и Deagle: impulse/int1, без предикта и ресэмплинга, нулевой touch_slop.", 2));
            cleaned.put(buildInjectCapsule("spray_ctrl", "Спрей · Контроль", "SH · INT1 · 360 ГЦ · БЕЗ DPI", "Ровный зажим и стабильная доводка по движущимся целям через int1/legacy, без сглаживания и без рывков.", 3));
            cleaned.put(buildInjectCapsule("ios_smooth", "Плавный · iOS", "SH · ONE-EURO · 240 ГЦ · БЕЗ DPI", "Мягкое плавное ведение прицела в стиле iOS: лёгкий one-euro фильтр, короткий предикт (1.1 мс) и мягкие таймауты.", 4));
            cleaned.put(buildInjectCapsule("raw_ios", "Raw 1:1 · Чистый", "SH · RAW 1:1 · 240 ГЦ · БЕЗ DPI", "Сырой ввод 1:1 без подмены трекера и без предикта — только срез системного сглаживания и задержек тапа.", 5));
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
                rollbackToLastValid();
                return false;
            }
            if (validationCode != 0) {
                rollbackToLastValid();
                return false;
            }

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
            boolean enabled = StrVault.d(42492, new byte[]{28,37,-35,29}).equalsIgnoreCase(value.trim()) || StrVault.m(2043607967, new byte[]{-77}).equals(value.trim());
            prefs.edit().putBoolean(KEY_PARAM_PREFIX + k, enabled).apply();
            return true;
        }
        return false;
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
            return Ed25519Verifier.verify(rawPubKey, data, signature);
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
            NetSecurityGuard.assertNetworkClean(I0lO.getInstance());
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
