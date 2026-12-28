package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

/**
 * 120-Minute Cool Gameplay Endurance Library (v208):
 * Prevents SoC overheating & thermal throttling across long sessions while preserving hardware thermal safety.
 */
final class SessionEndurance120Lib {

    private SessionEndurance120Lib() {}

    static String buildSustained120MinCmd(int targetHz) {
        StringBuilder sb = new StringBuilder();
        sb.append(OemThermalCoolingLib.buildAntiOverheatCmd(true));
        sb.append("settings put global net.tcp.default_init_rwnd 60 2>/dev/null; ");
        return sb.toString();
    }
}
