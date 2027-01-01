package com.teleport.so2.p0;

final class SessionEndurance120Lib {
    private SessionEndurance120Lib() {}
    static String buildSustained120MinCmd(int targetHz) {
        return OemThermalCoolingLib.buildAntiOverheatCmd(true);
    }
}
