package com.teleport.so2;

import android.content.Context;
import android.os.RemoteException;
import androidx.annotation.Keep;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Keep
public class ShizukuShellUserService extends IShellService.Stub {

    public ShizukuShellUserService() {
    }

    @Keep
    public ShizukuShellUserService(Context context) {
    }

    @Override
    public void destroy() throws RemoteException {
        System.exit(0);
    }

    @Override
    public String executeCommand(String command) throws RemoteException {
        if (command == null || command.trim().isEmpty()) {
            return "ERR:-1:empty command";
        }
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", command);
            pb.redirectErrorStream(true);
            process = pb.start();
            final Process procRef = process;
            final StringBuilder out = new StringBuilder();
            Thread readerThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(procRef.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (out.length() > 0) out.append("\n");
                        if (out.length() < 4000) out.append(line);
                    }
                } catch (Throwable ignored) {}
            });
            readerThread.setDaemon(true);
            readerThread.start();

            boolean finished = process.waitFor(6500, TimeUnit.MILLISECONDS);
            if (!finished) {
                try { process.destroyForcibly(); } catch (Throwable ignored) {}
                return "ERR:-2:timeout";
            }
            try { readerThread.join(300); } catch (InterruptedException ignored) {}
            int code = process.exitValue();
            return (code == 0 ? "OK:" : "ERR:") + code + ":" + out.toString();
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return "ERR:-1:" + msg;
        } finally {
            if (process != null) {
                try {
                    process.destroyForcibly();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
