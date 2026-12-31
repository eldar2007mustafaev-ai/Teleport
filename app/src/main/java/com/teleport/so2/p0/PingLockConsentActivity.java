package com.teleport.so2.p0;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;

public class PingLockConsentActivity extends Activity {
    private static final int REQ_VPN = 7701;

    public static void startOrRequest(Context ctx) {
        if (ctx == null) return;
        Intent prep = VpnService.prepare(ctx);
        if (prep == null) {
            Intent svc = new Intent(ctx.getApplicationContext(), PingLockVpnService.class);
            svc.setAction(PingLockVpnService.ACTION_START);
            ctx.getApplicationContext().startService(svc);
        } else {
            Intent act = new Intent(ctx, PingLockConsentActivity.class);
            act.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(act);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent prep = VpnService.prepare(this);
        if (prep == null) {
            startSvc();
            finish();
        } else {
            try { startActivityForResult(prep, REQ_VPN); } catch (Throwable t) { finish(); }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VPN && res == RESULT_OK) startSvc();
        finish();
    }

    private void startSvc() {
        Intent svc = new Intent(getApplicationContext(), PingLockVpnService.class);
        svc.setAction(PingLockVpnService.ACTION_START);
        startService(svc);
    }
}
