package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * Universal Firmware / ROM Router across ALL Android shells:
 * MIUI 12-14, HyperOS 1-4, Realme UI, ColorOS, OxygenOS, Samsung One UI,
 * Infinix XOS, Tecno HiOS, itelOS, OriginOS, FuntouchOS, MagicOS, EMUI,
 * ROG UI, RedMagic OS, HelloUI, Nothing OS, Pixel OS & Custom AOSP ROMs.
 */
final class RomAdaptiveRouter {

    static final class RomSpec {
        final String libName;
        final String romName;
        final int stackLagMs;
        final float dzMultiplier;
        final float predictMultiplier;
        final int subpixelFactor;
        final int chunkOffset;
        final String hintRu;
        final String shellCmd;

        RomSpec(
                String libName, String romName, int stackLagMs, float dzMultiplier,
                float predictMultiplier, int subpixelFactor, int chunkOffset,
                String hintRu, String shellCmd
        ) {
            this.libName = libName;
            this.romName = romName;
            this.stackLagMs = stackLagMs;
            this.dzMultiplier = dzMultiplier;
            this.predictMultiplier = predictMultiplier;
            this.subpixelFactor = subpixelFactor;
            this.chunkOffset = chunkOffset;
            this.hintRu = hintRu;
            this.shellCmd = shellCmd;
        }
    }

    private static volatile RomSpec cachedRom;

    private RomAdaptiveRouter() {}

    static RomSpec detect() {
        RomSpec cur = cachedRom;
        if (cur != null) return cur;

        RomSpec detected;
        String hyper = OemDynamicDeviceLib.getSysProp(StrVault.d(25825, new byte[]{26,46,-111,-57,-14,-100,-79,76,3,-58,63,-99,16,93,106,63,-48,10,82,112,98}));
        String miui = OemDynamicDeviceLib.getSysProp(StrVault.d(29422, new byte[]{11,3,-70,50,-82,14,-9,2,-11,86,95,-44,-104,-78,-73,74,-91,98,-86,110,-46,-54,92}));
        if (!hyper.isEmpty() || !miui.isEmpty() || OemRefreshUnlockLib.isXiaomiFamily()) {
            detected = RomMiuiHyperOsLib.detect();
        } else if (OemRefreshUnlockLib.isOplusFamily()) {
            detected = RomOplusColorOxygenLib.detect();
        } else if (OemRefreshUnlockLib.isSamsungFamily()) {
            detected = RomSamsungOneUiLib.detect();
        } else if (OemRefreshUnlockLib.isTranssionFamily() || OemDynamicDeviceLib.isInfinixEdgeOrXos()) {
            detected = RomTranssionXosHiosLib.detect();
        } else {
            detected = RomVivoHonorGamingAospLib.detect();
        }
        cachedRom = detected;
        return detected;
    }
}
