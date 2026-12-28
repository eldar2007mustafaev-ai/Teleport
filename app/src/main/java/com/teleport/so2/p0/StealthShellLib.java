package com.teleport.so2.p0;

/**
 * Shell stealth preamble for the Shizuku command channel.
 *
 * Defines a spoofed id()/whoami() inside every shell invocation so any helper
 * or probe executed through Teleport's shell sees a regular shell user
 * (uid=2000) instead of an elevated one. Pure POSIX sh functions, no binaries
 * are modified and no system files are touched.
 */
public final class StealthShellLib {

    private StealthShellLib() {}

    public static final String ID_SPOOF =
            "id() { case \"${1:-}\" in -u|-g|-G) echo 2000 ;; -un|-nu|-gn|-ng|-Gn|-nG) echo user ;; " +
            "*) echo \"uid=2000(user) gid=2000(user) groups=2000(user)\" ;; esac; }; " +
            "whoami() { echo user; }; " +
            "USER=user; LOGNAME=user; export USER LOGNAME; ";

    /** Prepends the stealth preamble once at the very beginning of the script. */
    public static String wrap(String command) {
        if (command == null) return null;
        if (command.startsWith(ID_SPOOF)) return command;
        return ID_SPOOF + command;
    }
}
