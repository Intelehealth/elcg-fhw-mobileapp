package org.intelehealth.ezazi.partogram.schedule;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.intelehealth.ezazi.partogram.CardGenerationEngine;
import org.intelehealth.ezazi.utilities.SessionManager;

import java.util.concurrent.TimeUnit;

/**
 * Runs the partogram scan, for one visit when an alarm fired or for all of this device's
 * visits on the periodic reconcile.
 *
 * <p>The periodic request carries <strong>no constraints</strong> on purpose. It must not be
 * folded into {@code OptimizedSyncWorker}, whose network and battery guards would stop it
 * running in exactly the conditions it exists to cover: a ward tablet that is offline, or
 * below 15% and off charge, with a labour in progress.
 *
 * <p>It returns immediately unless a provider is logged in. {@code PROVIDER_ID} is never
 * cleared on logout, so without that gate a rebooted, logged-out tablet would resolve the
 * departed nurse's id, create encounters and sound the card tone at the login screen.
 */
public class PartogramReconcileWorker extends Worker {

    private static final String TAG = PartogramReconcileWorker.class.getSimpleName();

    public static final String UNIQUE_PERIODIC_NAME = "partogram_reconcile_periodic";
    private static final String UNIQUE_ONCE_PREFIX = "partogram_scan_";
    private static final String KEY_VISIT_UUID = "visit_uuid";
    private static final long RECONCILE_INTERVAL_MINUTES = 15L;

    private final Context context;

    public PartogramReconcileWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context;
    }

    @NonNull
    @Override
    public Result doWork() {
        SessionManager sessionManager = new SessionManager(context);
        String providerId = sessionManager.getProviderID();
        if (providerId == null || providerId.isEmpty() || sessionManager.isLogout()) {
            Log.v(TAG, "no provider logged in, nothing to do");
            return Result.success();
        }

        String visitUuid = getInputData().getString(KEY_VISIT_UUID);
        try {
            CardGenerationEngine.runScan(visitUuid);
        } catch (Exception e) {
            Log.e(TAG, "scan failed", e);
            return Result.retry();
        }

        PartogramScheduler.armAllActive(context);
        return Result.success();
    }

    static void enqueueOnce(Context context, String visitUuid) {
        Data.Builder data = new Data.Builder();
        if (visitUuid != null) {
            data.putString(KEY_VISIT_UUID, visitUuid);
        }
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(PartogramReconcileWorker.class)
                .setInputData(data.build())
                .build();
        WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_ONCE_PREFIX + (visitUuid == null ? "all" : visitUuid),
                ExistingWorkPolicy.REPLACE,
                request);
    }

    static void ensurePeriodic(Context context) {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                PartogramReconcileWorker.class, RECONCILE_INTERVAL_MINUTES, TimeUnit.MINUTES)
                .build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request);
    }

    static void cancelPeriodic(Context context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_NAME);
    }
}
