package org.intelehealth.ezazi.partogram.schedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Receives the exact alarm for one visit and immediately hands off to WorkManager.
 *
 * <p>Does no work itself. {@code onReceive} has roughly ten seconds before an ANR and the
 * scan iterates every active visit and writes to the database, so the alarm and the periodic
 * reconcile deliberately share one worker rather than having two code paths that could drift
 * apart.
 */
public class PartogramAlarmReceiver extends BroadcastReceiver {

    private static final String TAG = PartogramAlarmReceiver.class.getSimpleName();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String visitUuid = intent.getStringExtra(PartogramScheduler.EXTRA_VISIT_UUID);
        Log.v(TAG, "alarm fired for " + visitUuid);
        PartogramReconcileWorker.enqueueOnce(context, visitUuid);
    }
}
