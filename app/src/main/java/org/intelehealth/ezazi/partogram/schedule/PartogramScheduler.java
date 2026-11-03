package org.intelehealth.ezazi.partogram.schedule;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import org.intelehealth.ezazi.app.IntelehealthApplication;
import org.intelehealth.ezazi.database.dao.VisitsDAO;
import org.intelehealth.ezazi.models.dto.VisitDTO;
import org.intelehealth.ezazi.partogram.CardGenerationEngine;
import org.intelehealth.ezazi.utilities.NotificationUtils;
import org.intelehealth.ezazi.utilities.SessionManager;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single entry point for arming, re-arming and cancelling the partogram card cycle.
 *
 * <p>Replaces the 60-second poll that used to run inside a foreground service. The service
 * could not survive Android 15's 6-hour {@code dataSync} cap, which would have stopped a
 * labour chart advancing mid-labour.
 *
 * <p>The alarm is a hint, never the authority. It only prompts a scan; whether a card is
 * actually due is re-derived from {@code encounter_time} by {@link CardGenerationEngine}
 * exactly as the poll derived it. An alarm that fires early, late or twice therefore cannot
 * change what is written.
 *
 * <p>Every PendingIntent is keyed by visit UUID in the Intent {@code data}, because
 * PendingIntent equality ignores extras: keying on extras alone would make each new
 * admission overwrite the previous visit's alarm, and only the most recent woman would
 * advance.
 */
public final class PartogramScheduler {

    private static final String TAG = PartogramScheduler.class.getSimpleName();

    public static final String ACTION_PARTOGRAM_DUE = "org.intelehealth.ezazi.PARTOGRAM_DUE";
    public static final String EXTRA_VISIT_UUID = "visit_uuid";

    private static final String DATA_SCHEME = "ezazi";
    private static final long MIN_DELAY_MILLIS = 60_000L;

    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();

    private PartogramScheduler() {
    }

    /**
     * Whether the OS will accept an exact alarm from this app right now.
     *
     * <p>Below API 31 exact alarms need no permission. From API 31 SCHEDULE_EXACT_ALARM gates
     * them, and from API 33 it is not granted on install, so this stays false until the user
     * turns it on.
     */
    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return alarmManager != null && alarmManager.canScheduleExactAlarms();
    }

    private static PendingIntent pendingIntentFor(Context context, String visitUuid, boolean forCancel) {
        Intent intent = new Intent(context, PartogramAlarmReceiver.class);
        intent.setAction(ACTION_PARTOGRAM_DUE);
        intent.setData(Uri.parse(DATA_SCHEME + "://partogram/" + visitUuid));
        intent.putExtra(EXTRA_VISIT_UUID, visitUuid);
        int flags = NotificationUtils.getPendingIntentFlag();
        if (forCancel) {
            flags = flags | PendingIntent.FLAG_NO_CREATE;
        }
        return PendingIntent.getBroadcast(context, 0, intent, flags);
    }

    /**
     * Arms the next card for one visit, or cancels it when the visit has nothing left to do.
     * Safe to call repeatedly: an exact alarm with the same PendingIntent replaces the
     * previous one rather than stacking.
     */
    public static void armFor(Context context, String visitUuid) {
        if (visitUuid == null || visitUuid.isEmpty()) return;
        Long delay = CardGenerationEngine.nextDueDelayMillis(visitUuid);
        if (delay == null) {
            cancelFor(context, visitUuid);
            return;
        }
        long triggerAt = System.currentTimeMillis() + Math.max(delay, MIN_DELAY_MILLIS);
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt,
                    pendingIntentFor(context, visitUuid, false));
            Log.v(TAG, "armed " + visitUuid + " in " + delay + "ms");
        } catch (SecurityException e) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt,
                    pendingIntentFor(context, visitUuid, false));
            Log.w(TAG, "exact alarms unavailable, fell back to inexact for " + visitUuid);
        }
    }

    public static void cancelFor(Context context, String visitUuid) {
        if (visitUuid == null || visitUuid.isEmpty()) return;
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        PendingIntent existing = pendingIntentFor(context, visitUuid, true);
        if (existing != null) {
            alarmManager.cancel(existing);
            existing.cancel();
            Log.v(TAG, "cancelled " + visitUuid);
        }
    }

    /**
     * Re-arms every visit this device currently owns. This is the reconcile path: it repairs
     * chains broken by reboot, process death or an OEM battery manager dropping an alarm.
     */
    public static void armAllActive(Context context) {
        IO_EXECUTOR.execute(() -> {
            String providerId = new SessionManager(context).getProviderID();
            if (providerId == null || providerId.isEmpty()) return;
            List<VisitDTO> visits = new VisitsDAO().getAllActiveVisitByProviderId(providerId);
            for (VisitDTO visit : visits) {
                armFor(context, visit.getUuid());
            }
        });
    }

    /**
     * Cancels every armed alarm and stops the reconcile. Called on logout, so a departed
     * nurse's visits cannot keep generating cards or sounding the card tone at the login
     * screen on a tablet nobody is signed in to.
     */
    public static void cancelAll(Context context) {
        String providerId = new SessionManager(context).getProviderID();
        if (providerId != null && !providerId.isEmpty()) {
            List<VisitDTO> visits = new VisitsDAO().getAllActiveVisitByProviderId(providerId);
            for (VisitDTO visit : visits) {
                cancelFor(context, visit.getUuid());
            }
        }
        PartogramReconcileWorker.cancelPeriodic(context);
    }

    public static void ensureReconcile(Context context) {
        PartogramReconcileWorker.ensurePeriodic(context);
    }

    public static void armFor(String visitUuid) {
        armFor(IntelehealthApplication.getAppContext(), visitUuid);
    }
}
