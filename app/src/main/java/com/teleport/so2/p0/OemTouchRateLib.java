package com.teleport.so2.p0;

final class OemTouchRateLib {
    static final int TARGET_POLL_HZ = 240;
    private OemTouchRateLib() {}

    static String buildForce240HzShellCmd(int requestedHz) {
        return FixSensCoreLib.buildRawToggleCmd(true);
    }
}
