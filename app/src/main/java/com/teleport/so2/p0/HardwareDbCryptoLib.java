package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.InflaterInputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class HardwareDbCryptoLib {

    static final class StreamMatchResult {
        final boolean verified;
        final int totalCount;
        final String matchedRow;

        StreamMatchResult(boolean verified, int totalCount, String matchedRow) {
            this.verified = verified;
            this.totalCount = totalCount;
            this.matchedRow = matchedRow;
        }
    }

    private static final int[] KEY_ENC = new int[]{
            0x7A, 0x19, 0xC4, 0x52, 0xE8, 0x33, 0x91, 0x0D,
            0x4F, 0xB6, 0x22, 0x8E, 0x65, 0xD1, 0x1A, 0xA9,
            0x3C, 0xF7, 0x58, 0x04, 0xE2, 0x6B, 0x9D, 0x41,
            0x85, 0x1E, 0xC0, 0x73, 0x2F, 0xB4, 0x50, 0x96
    };

    private static final byte[] MAGIC_MASKED = new byte[]{
            (byte) ('T' ^ 0xA7), (byte) ('P' ^ 0xA7), (byte) ('D' ^ 0xA7), (byte) ('B' ^ 0xA7),
            (byte) ('1' ^ 0xA7), (byte) ('5' ^ 0xA7), (byte) ('4' ^ 0xA7), (byte) ('!' ^ 0xA7)
    };

    private HardwareDbCryptoLib() {}

    private static byte[] deriveMasterKey() {
        byte[] k = new byte[32];
        for (int i = 0; i < 32; i++) {
            int mask = (0x6B ^ ((i * 53 + 0x1F) & 0xFF)) & 0xFF;
            k[i] = (byte) ((KEY_ENC[i] ^ mask) & 0xFF);
        }
        return k;
    }

    private static boolean ctEquals(byte[] a, int aOff, byte[] b, int bOff, int len) {
        int diff = 0;
        for (int i = 0; i < len; i++) {
            diff |= (a[aOff + i] ^ b[bOff + i]) & 0xFF;
        }
        return diff == 0;
    }

    private static int readBeInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
                | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFF);
    }

    static StreamMatchResult streamMatchDevice(
            Context ctx,
            String[] exactKeys,
            String combinedSearch,
            boolean preferTablet
    ) {
        if (ctx == null) return new StreamMatchResult(false, 0, "");
        try {
            byte[] blob;
            try (InputStream is = ctx.getApplicationContext().getAssets().open(StrVault.d(28748, new byte[]{-43,-26,84,56,-1,-123,118,-120,125,-30,35,49,124,19,-88,-80}));
                 ByteArrayOutputStream bos = new ByteArrayOutputStream(1850000)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                blob = bos.toByteArray();
            }
            if (blob.length < 64) return new StreamMatchResult(false, 0, "");
            if (!ctEquals(blob, 0, MAGIC_MASKED, 0, 8)) return new StreamMatchResult(false, 0, "");

            int headerCount = readBeInt(blob, 24);
            int cipherLen = readBeInt(blob, 28);
            if (cipherLen <= 0 || 32 + cipherLen + 32 != blob.length) {
                return new StreamMatchResult(false, 0, "");
            }

            byte[] masterKey = deriveMasterKey();
            try {
                Mac mac = Mac.getInstance(StrVault.d(32349, new byte[]{-5,-3,-69,-23,-18,109,-24,18,-56,-6}));
                mac.init(new SecretKeySpec(masterKey, StrVault.d(35950, new byte[]{-63,-82,-120,106,-12,97,-105,-100,-86,-13})));
                mac.update(blob, 0, 32 + cipherLen);
                byte[] expectedTag = mac.doFinal();
                if (!ctEquals(expectedTag, 0, blob, 32 + cipherLen, 32)) {
                    return new StreamMatchResult(false, 0, "");
                }

                byte[] comp = new byte[cipherLen];
                MessageDigest sha = MessageDigest.getInstance(StrVault.d(39551, new byte[]{60,63,-83,-3,-72,-15,-43}));
                byte[] ctr = new byte[4];
                int blocks = (cipherLen + 31) / 32;
                for (int blk = 0; blk < blocks; blk++) {
                    ctr[0] = (byte) ((blk >>> 24) & 0xFF);
                    ctr[1] = (byte) ((blk >>> 16) & 0xFF);
                    ctr[2] = (byte) ((blk >>> 8) & 0xFF);
                    ctr[3] = (byte) (blk & 0xFF);
                    sha.reset();
                    sha.update(masterKey);
                    sha.update(blob, 8, 16);
                    sha.update(ctr);
                    byte[] ks = sha.digest();
                    int start = blk * 32;
                    int end = Math.min(start + 32, cipherLen);
                    for (int j = start; j < end; j++) {
                        comp[j] = (byte) (blob[32 + j] ^ ks[j - start]);
                    }
                }
                blob = null;

                String exactMatchRow = "";
                String bestSubRow = "";
                int bestSubScore = 0;
                int linesSeen = 0;

                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(new InflaterInputStream(new ByteArrayInputStream(comp)), StandardCharsets.UTF_8),
                        32768)) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.isEmpty()) continue;
                        linesSeen++;
                        if (!exactMatchRow.isEmpty()) break;
                        int p1 = line.indexOf('|');
                        if (p1 < 0) continue;
                        int p2 = line.indexOf('|', p1 + 1);
                        if (p2 < 0) continue;
                        int p3 = line.indexOf('|', p2 + 1);
                        if (p3 < 0) continue;
                        String tokCsv = line.substring(p2 + 1, p3);
                        if (tokCsv.isEmpty()) continue;

                        boolean isPadRow = line.contains(StrVault.d(43152, new byte[]{85,-31,-61}));
                        int tStart = 0;
                        int tLenAll = tokCsv.length();
                        while (tStart < tLenAll) {
                            int comma = tokCsv.indexOf(',', tStart);
                            if (comma < 0) comma = tLenAll;
                            String tok = tokCsv.substring(tStart, comma).trim().toLowerCase(Locale.US);
                            tStart = comma + 1;
                            int tl = tok.length();
                            if (tl < 3) continue;

                            if (exactKeys != null) {
                                for (String ek : exactKeys) {
                                    if (ek != null && ek.equals(tok)) {
                                        if (isPadRow == preferTablet || exactMatchRow.isEmpty()) {
                                            exactMatchRow = line;
                                        }
                                        break;
                                    }
                                }
                            }
                            if (!exactMatchRow.isEmpty()) break;

                            if (combinedSearch != null && tl >= 5 && combinedSearch.contains(" " + tok + " ")) {
                                String rowBrand = line.substring(p1 + 1, p2).trim().toLowerCase(Locale.US);
                                boolean brandOk = rowBrand.isEmpty() || combinedSearch.contains(" " + rowBrand + " ")
                                        || (rowBrand.equals("xiaomi") && (combinedSearch.contains(" redmi ") || combinedSearch.contains(" poco ")));
                                if (brandOk) {
                                    int score = tl * 3 + (isPadRow == preferTablet ? 6 : 0);
                                    if (score > bestSubScore) { bestSubScore = score; bestSubRow = line; }
                                }
                            }
                        }
                    }
                }
                int reportedTotal = Math.max(headerCount, linesSeen);
                String chosen = !exactMatchRow.isEmpty() ? exactMatchRow : bestSubRow;
                return new StreamMatchResult(reportedTotal >= 200000, reportedTotal, chosen);
            } finally {
                for (int i = 0; i < masterKey.length; i++) masterKey[i] = 0;
            }
        } catch (Throwable ignored) {
            return new StreamMatchResult(false, 0, "");
        }
    }
}
