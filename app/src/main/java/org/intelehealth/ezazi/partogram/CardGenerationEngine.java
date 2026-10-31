package org.intelehealth.ezazi.partogram;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.google.gson.Gson;

import org.intelehealth.ezazi.R;
import org.intelehealth.ezazi.activities.homeActivity.HomeActivity;
import org.intelehealth.ezazi.app.AppConstants;
import org.intelehealth.ezazi.app.IntelehealthApplication;
import org.intelehealth.ezazi.database.dao.EncounterDAO;
import org.intelehealth.ezazi.database.dao.ObsDAO;
import org.intelehealth.ezazi.database.dao.VisitAttributeListDAO;
import org.intelehealth.ezazi.database.dao.VisitsDAO;
import org.intelehealth.ezazi.models.dto.EncounterDTO;
import org.intelehealth.ezazi.models.dto.ObsDTO;
import org.intelehealth.ezazi.models.dto.VisitDTO;
import org.intelehealth.ezazi.partogram.schedule.PartogramScheduler;
import org.intelehealth.ezazi.partogram.utils.Stage3EncounterHelper;
import org.intelehealth.ezazi.services.firebase_services.FirebaseRealTimeDBUtils;
import org.intelehealth.ezazi.syncModule.SyncUtils;
import org.intelehealth.ezazi.utilities.NotificationUtils;
import org.intelehealth.ezazi.utilities.SessionManager;
import org.intelehealth.ezazi.utilities.UuidDictionary;
import org.intelehealth.ezazi.utilities.exception.DAOException;
import org.intelehealth.klivekit.utils.DateTimeUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

public class CardGenerationEngine {
    private static final String TAG = CardGenerationEngine.class.getName();
    private static final ReentrantLock SCAN_LOCK = new ReentrantLock();

    public static void scanForNewCardEligibility() {
        runScan(null);
    }

    /**
     * Runs the eligibility scan for one visit, or for every visit this device owns when
     * onlyVisitUuid is null.
     *
     * <p>Two callers can now overlap where the old 60-second poll had exactly one, so the
     * scan is serialised with a non-blocking tryLock: a second caller skips rather than
     * queues, because it would read the same database state and have nothing to add.
     */
    public static void runScan(String onlyVisitUuid) {
        if (!SCAN_LOCK.tryLock()) {
            Log.v(TAG, "scan already in progress, skipping");
            return;
        }
        try {
            performScan(onlyVisitUuid);
        } finally {
            SCAN_LOCK.unlock();
        }
    }

    private static void performScan(String onlyVisitUuid) {
        ArrayList<EncounterDTO> encounters = new ArrayList<>();
        ArrayList<ObsDTO> observations = new ArrayList<>();
        VisitsDAO visitsDAO = new VisitsDAO();
        EncounterDAO encounterDAO = new EncounterDAO();
        String providerId = new SessionManager(IntelehealthApplication.getAppContext()).getProviderID();
        List<VisitDTO> visitDTOList = visitsDAO.getAllActiveVisitByProviderId(providerId);
        Log.v(TAG, "visitDTOList count - " + visitDTOList.size());

        boolean matchedRequestedVisit = false;

        for (int i = 0; i < visitDTOList.size(); i++) {
            String visitUid = visitDTOList.get(i).getUuid();
            if (onlyVisitUuid != null && !onlyVisitUuid.equals(visitUid)) continue;
            matchedRequestedVisit = true;
            Log.v(TAG, "visitUid - " + new Gson().toJson(visitDTOList.get(i)));
            Log.v(TAG, "visitUid - " + visitUid);
            EncounterDTO encounterDTO = encounterDAO.getEncounterByVisitUUIDLimit1(visitUid);
            if (encounterDTO != null && encounterDTO.getVisituuid().equals(visitUid)) {
                String latestEncounterTime = encounterDTO.getEncounterTime(); //eg. 2022-06-30T19:58:05.935+0530
                if (latestEncounterTime == null) continue;
                String latestEncounterName = encounterDAO.getEncounterTypeNameByUUID(encounterDTO.getEncounterTypeUuid()); //eg. Stage1_Hour1_1
                Log.v(TAG, "latestEncounterTime - " + latestEncounterTime);
                Log.v(TAG, "latestEncounterName - " + latestEncounterName);
                if (latestEncounterName != null && latestEncounterName.length() > 0) {
//                    Date encounterDate = DateTimeUtils.parseUTCDate(latestEncounterTime, DateAndTimeUtils.FORMAT_UTC);
//                    Date currentDate = DateTimeUtils.getCurrentDate(DateTimeUtils.getUTCTimeZone());

//                        SimpleDateFormat f2 = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.ENGLISH);
//                        SimpleDateFormat f3 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH);
//                        Date latestEncounterDate = latestEncounterTime.contains("T") || latestEncounterTime.contains("+") ? f2.parse(latestEncounterTime) : f3.parse(latestEncounterTime);
//
//                        Calendar c2 = Calendar.getInstance();
//                        c2.setTime(latestEncounterDate);
//                        c2.set(Calendar.SECOND, 0);
//                        c2.set(Calendar.MILLISECOND, 0);
//                        Calendar now = Calendar.getInstance();
//                        now.setTime(new Date());
//                        now.set(Calendar.SECOND, 0);
//                        now.set(Calendar.MILLISECOND, 0);

//                    long diff = currentDate.getTime() - encounterDate.getTime();//as given

//                    long seconds = TimeUnit.MILLISECONDS.toSeconds(diff);
                    long minutes = DateTimeUtils.getMinDiffWithCurrentDate(latestEncounterTime, AppConstants.UTC_FORMAT);
                    Log.v(TAG, "minutes - " + minutes);
//                    Log.v(TAG, "seconds - " + seconds);

                    Map<String, String> log = new HashMap<>();
                    log.put("TAG", TAG);
                    log.put("action", "scanForNewCardEligibility");
                    log.put("visitUid", visitUid);
                    log.put("latestEncounterTime", latestEncounterTime);
                    log.put("latestEncounterName", latestEncounterName);
                    log.put("minutes", String.valueOf(minutes));
                    FirebaseRealTimeDBUtils.logData(log);
                    Log.v(TAG, "latestEncounterName : " + latestEncounterName);
                    Log.v(TAG, "latestencountertime : " + latestEncounterTime);

                    if (latestEncounterName.toLowerCase().contains("stage1")) {
                        if (minutes >= 30) {
                            /* //out of time -decision pending*/
                            if (checkVisitEncounterReachToLimitForStage1(latestEncounterName)) {
                                closeReachToLimitVisit(visitUid);
                            } else {
                                // get next encounter name
                                String nextEncounterTypeName = getNextEncounterTypeName(latestEncounterName);
                                if (nextEncounterTypeName != null) {
                                    Log.v(TAG, "nextEncounterTypeName - " + nextEncounterTypeName);
                                    createNewEncounter(encounters, observations, providerId, visitUid, nextEncounterTypeName);
                                }
                            }
                        }
                    } else if (latestEncounterName.toLowerCase().contains("stage2")) {
                        //Log.d(TAG, "scanForNewCardEligibility: minutes : " + minutes);

                        if (minutes >= 15) {
                            //out of time -decision pending
                            if (checkVisitEncounterReachToLimit(latestEncounterName)) {
                                closeReachToLimitVisit(visitUid);
                            } else {
                                // get next encounter name
                                String nextEncounterTypeName = getNextEncounterTypeName(latestEncounterName);
                                if (nextEncounterTypeName != null) {
                                    //Log.v(TAG, "nextEncounterTypeName - " + nextEncounterTypeName);
                                    createNewEncounter(encounters, observations, providerId, visitUid, nextEncounterTypeName);
                                }
                            }
                        }
                    } else if (latestEncounterName.toLowerCase().contains("stage3")) {
                        Log.d(TAG, "scanForNewCardEligibility: in stage 3");
                        int requiredMinutes = Stage3EncounterHelper.INSTANCE.getRequiredIntervalMinutes(latestEncounterName);

                        long now = System.currentTimeMillis();
                        long lastTimeMillis = convertUtcToMillis(latestEncounterTime);

                        //long now = System.currentTimeMillis();
                        long diffMinutes = (now - lastTimeMillis) / (60 * 1000);

                        if (diffMinutes >= requiredMinutes) {
                            String nextEncounterTypeName = Stage3EncounterHelper.INSTANCE.getNextStage3Encounter(latestEncounterName);

                            if (nextEncounterTypeName == null) {
                                closeReachToLimitVisit(visitUid);
                            } else {
                                createNewEncounter(encounters, observations, providerId, visitUid, nextEncounterTypeName);
                            }

                        }
                    }
                }
            }
        }

        if (onlyVisitUuid != null && !matchedRequestedVisit) {
            PartogramScheduler.cancelFor(IntelehealthApplication.getAppContext(), onlyVisitUuid);
            return;
        }

        boolean isInserted = false;

        try {
            isInserted = insertEncounters(encounters, observations);
        } catch (DAOException e) {
            throw new RuntimeException(e);
        }

        if (isInserted) {
            new SyncUtils().syncBackground();
            alertToCollectHistoryData();
            isNewEncounterCreated();
        }
    }

    /**
     * Milliseconds until this visit's next card is due, or null when nothing should be armed
     * because the sequence has ended or the visit is unreadable.
     *
     * <p>Reuses the same elapsed-time maths the scan uses for each stage, so an alarm cannot
     * be armed on a different clock from the one that decides eligibility.
     */
    public static Long nextDueDelayMillis(String visitUuid) {
        if (visitUuid == null || visitUuid.isEmpty()) return null;
        EncounterDAO encounterDAO = new EncounterDAO();
        EncounterDTO encounterDTO = encounterDAO.getEncounterByVisitUUIDLimit1(visitUuid);
        if (encounterDTO == null || encounterDTO.getEncounterTime() == null) return null;
        String name = encounterDAO.getEncounterTypeNameByUUID(encounterDTO.getEncounterTypeUuid());
        if (name == null || name.isEmpty()) return null;
        String lower = name.toLowerCase();
        String latestEncounterTime = encounterDTO.getEncounterTime();

        boolean alreadyDecisionPending =
                new VisitAttributeListDAO().isSameOutcomePendingValueExist(visitUuid, "true");

        long remainingMinutes;
        if (lower.contains("stage1")) {
            if (checkVisitEncounterReachToLimitForStage1(name) && alreadyDecisionPending) return null;
            remainingMinutes = 30 - DateTimeUtils.getMinDiffWithCurrentDate(latestEncounterTime, AppConstants.UTC_FORMAT);
        } else if (lower.contains("stage2")) {
            if (checkVisitEncounterReachToLimit(name) && alreadyDecisionPending) return null;
            remainingMinutes = 15 - DateTimeUtils.getMinDiffWithCurrentDate(latestEncounterTime, AppConstants.UTC_FORMAT);
        } else if (lower.contains("stage3")) {
            if (Stage3EncounterHelper.INSTANCE.getNextStage3Encounter(name) == null && alreadyDecisionPending) {
                return null;
            }
            int requiredMinutes = Stage3EncounterHelper.INSTANCE.getRequiredIntervalMinutes(name);
            long elapsed = (System.currentTimeMillis() - convertUtcToMillis(latestEncounterTime)) / (60 * 1000);
            remainingMinutes = requiredMinutes - elapsed;
        } else {
            return null;
        }

        if (remainingMinutes < 0) remainingMinutes = 0;
        return remainingMinutes * 60L * 1000L;
    }

    private static void isNewEncounterCreated() {
        Intent intent = new Intent(AppConstants.CURRENT_ENC_EDIT_INTENT_ACTION);
        intent.putExtra("newEncounter", true);
        intent.setPackage(IntelehealthApplication.getInstance().getPackageName());
        IntelehealthApplication.getAppContext().sendBroadcast(intent);
    }

    private static boolean insertEncounters(ArrayList<EncounterDTO> encounters,
                                            ArrayList<ObsDTO> observations) throws DAOException {
        Log.e(TAG, "New Encounters => " + encounters.size());
        Log.e(TAG, "New Obs => " + observations.size());
        if (encounters.size() > 0) {
            EncounterDAO encounterDAO = new EncounterDAO();
            ArrayList<EncounterDTO> stillMissing = new ArrayList<>();
            for (EncounterDTO encounter : encounters) {
                if (!encounterDAO.isEncounterAlreadyAvailable(encounter.getVisituuid(),
                        encounter.getEncounterTypeUuid())) {
                    stillMissing.add(encounter);
                }
            }
            if (stillMissing.isEmpty()) return false;
            ArrayList<String> insertedUuids = new ArrayList<>();
            for (EncounterDTO encounter : stillMissing) {
                insertedUuids.add(encounter.getUuid());
            }
            ArrayList<ObsDTO> pairedObservations = new ArrayList<>();
            for (ObsDTO obs : observations) {
                if (insertedUuids.contains(obs.getEncounteruuid())) {
                    pairedObservations.add(obs);
                }
            }
            encounterDAO.createBulkEncountersToDB(stillMissing);
            ObsDAO obsDAO = new ObsDAO();
            return obsDAO.insertObsToDb(pairedObservations, TAG);
        } else return false;
    }

    private static void playSound() {
        try {
            int callState = ((TelephonyManager) IntelehealthApplication.getInstance().getSystemService(Context.TELEPHONY_SERVICE)).getCallState();
            if (callState == TelephonyManager.CALL_STATE_IDLE) {
                MediaPlayer mediaPlayer = MediaPlayer.create(IntelehealthApplication.getAppContext(), R.raw.al_1);
                mediaPlayer.start();
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void createNewEncounter(ArrayList<EncounterDTO> encounters,
                                           ArrayList<ObsDTO> observations,
                                           String providerId,
                                           String visit_UUID, String nextEncounterTypeName) {
        EncounterDAO encounterDAO = new EncounterDAO();
        EncounterDTO encounterDTO = new EncounterDTO();
        String encounterTypeUuid = encounterDAO.getEncounterTypeUuid(nextEncounterTypeName);
        if (encounterTypeUuid != null && encounterTypeUuid.length() > 0) {
            if (encounterDAO.isEncounterAlreadyAvailable(visit_UUID, encounterTypeUuid)) {
                Log.v(TAG, "already present, skipping " + nextEncounterTypeName + " for " + visit_UUID);
                return;
            }
            encounterDTO.setUuid(UUID.randomUUID().toString());
            encounterDTO.setVisituuid(visit_UUID);
            encounterDTO.setEncounterTime(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
            encounterDTO.setProvideruuid(providerId);
            encounterDTO.setEncounterTypeUuid(encounterTypeUuid);
            encounterDTO.setSyncd(false); // false as this is the one that is started and would be pushed in the payload...
            encounterDTO.setVoided(0);
            encounterDTO.setPrivacynotice_value("true");

            Map<String, String> log = new HashMap<>();
            log.put("TAG", TAG);
            log.put("action", "createNewEncounter");
            log.put("value", new Gson().toJson(encounterDAO));
            log.put("nextEncounterTypeName", nextEncounterTypeName);
            FirebaseRealTimeDBUtils.logData(log);
            SessionManager sessionManager = new SessionManager(IntelehealthApplication.getAppContext());
            encounters.add(encounterDTO);
            observations.add(new ObsDAO().createObs(encounterDTO.getUuid(), EncounterDTO.Type.NORMAL.name(), sessionManager.getCreatorID(), TAG));
//            try {
//                boolean status = encounterDAO.createEncountersToDB(encounterDTO);
//                if (status) {
//                    SessionManager sessionManager = new SessionManager(IntelehealthApplication.getAppContext());
//
//                    new ObsDAO().createEncounterType(encounterDTO.getUuid(), EncounterDTO.Type.NORMAL.name(), sessionManager.getCreatorID(), TAG);
////                    new VisitsDAO().updateVisitSync(encounterDTO.getVisituuid(), "false");
//                    Intent intent = new Intent(AppConstants.NEW_CARD_INTENT_ACTION);
//                    IntelehealthApplication.getAppContext().sendBroadcast(intent);
//                    sendNotification("Alert!", "Time to collect the History data!", null);
//                    int callState = ((TelephonyManager) IntelehealthApplication.getInstance().getSystemService(Context.TELEPHONY_SERVICE)).getCallState();
//                    if (callState == TelephonyManager.CALL_STATE_IDLE) {
//                        playSound();
//                    }
//
//                }
//            } catch (DAOException e) {
//                e.printStackTrace();
//            }
        }
    }

    private static void alertToCollectHistoryData() {
        Intent intent = new Intent(AppConstants.NEW_CARD_INTENT_ACTION);
        intent.setPackage(IntelehealthApplication.getInstance().getPackageName());
        intent.setPackage(IntelehealthApplication.getInstance().getPackageName());
        IntelehealthApplication.getAppContext().sendBroadcast(intent);
        sendNotification("Alert!", "Time to collect the History data!", null);
        playSound();
    }

    private static boolean checkVisitEncounterReachToLimit(String encounterTypeName) {
        if (!encounterTypeName.toLowerCase().contains("stage") && !encounterTypeName.toLowerCase().contains("hour"))
            return false;
        String[] parts = encounterTypeName.toLowerCase().replaceAll("stage", "").replaceAll("hour", "").split("_");
        if (parts.length != 3) return false;
        int stageNumber = Integer.parseInt(parts[0]);
        int hourNumber = Integer.parseInt(parts[1]);
        int cardNumber = Integer.parseInt(parts[2]);

        return stageNumber == 2 && hourNumber == 5 && cardNumber == 4;
    }

    private static void closeReachToLimitVisit(String visitId) {
        Log.d(TAG, "kz11closeReachToLimitVisit: visitid :: " + visitId);
        Log.d(TAG, "kz11closeReachToLimitVisit: check insert value :");
        if (new VisitAttributeListDAO().isSameOutcomePendingValueExist(visitId, "true"))
            return;
        long updated = new VisitAttributeListDAO().updateVisitAttribute(visitId, UuidDictionary.DECISION_PENDING, "true");
        if (updated > 0) {
            try {
                VisitsDAO visitsDAO = new VisitsDAO();
                visitsDAO.updateVisitSync(visitId, "false");
                Intent intent = new Intent(AppConstants.VISIT_DECISION_PENDING_ACTION);
                intent.setPackage(IntelehealthApplication.getInstance().getPackageName());
                IntelehealthApplication.getAppContext().sendBroadcast(intent);
            } catch (DAOException e) {
                throw new RuntimeException(e);
            }
        }
//        ObsDAO obsDAO = new ObsDAO();
//        try {
//            String encounterUuid = new EncounterDAO().insertVisitCompleteEncounterToDb(visitId, sessionManager.getProviderID());
//            if (encounterUuid != null && encounterUuid.length() > 0) {
//                boolean isInserted = obsDAO.insert_Obs(encounterUuid, sessionManager.getCreatorID(), CompletedVisitStatus.OutOfTime.OUT_OF_TIME.value(), CompletedVisitStatus.OutOfTime.OUT_OF_TIME.uuid());
//                if (isInserted) {
//                    VisitsDAO visitsDAO = new VisitsDAO();
//                    visitsDAO.updateVisitEnddate(visitId, AppConstants.dateAndTimeUtils.currentDateTime());
//                    new VisitAttributeListDAO().markVisitAsRead(visitId);
//                    Intent intent = new Intent(AppConstants.VISIT_OUT_OF_TIME_ACTION);
//                    IntelehealthApplication.getAppContext().sendBroadcast(intent);
//                }
//            }
//        } catch (DAOException e) {
//            throw new RuntimeException(e);
//        }
    }

    private static String getNextEncounterTypeName(String encounterTypeName) {
        if (!encounterTypeName.toLowerCase().contains("stage") && !encounterTypeName.toLowerCase().contains("hour"))
            return null;
        String[] parts = encounterTypeName.toLowerCase().replaceAll("stage", "").replaceAll("hour", "").split("_");
        if (parts.length != 3) return null;
        int stageNumber = Integer.parseInt(parts[0]);
        int hourNumber = Integer.parseInt(parts[1]);
        int cardNumber = Integer.parseInt(parts[2]);
        if (stageNumber == 1) {
            if (cardNumber == 1) {
                cardNumber = 2;
            } else {
                hourNumber += 1;
                cardNumber = 1;
                if (hourNumber >= 21) {
                    stageNumber = 2;
                    hourNumber = 1;
                }
            }
        } else {
            if (cardNumber < 4) {
                cardNumber += 1;
            } else {
                hourNumber += 1;
                cardNumber = 1;

            }
        }
        return "Stage" + stageNumber + "_" + "Hour" + hourNumber + "_" + cardNumber;

    }

    private static void sendNotification(String title, String message, PendingIntent pendingIntent) {

        if (pendingIntent == null) {
            Intent intent = new Intent(IntelehealthApplication.getAppContext(), HomeActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            pendingIntent = PendingIntent.getActivity(IntelehealthApplication.getAppContext(), 0, intent, NotificationUtils.getPendingIntentFlag());
        }
        String channelId = "CHANNEL_ID_1";

        //Uri defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        Uri defaultSoundUri = Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + IntelehealthApplication.getAppContext().getPackageName() + "/" + R.raw.al_1);
        NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(IntelehealthApplication.getAppContext(), channelId).
                setSmallIcon(R.drawable.ic_notification)
                //.setContentTitle("Firebase Push Notification")
                .setContentTitle(title).setContentText(message).setAutoCancel(true).setContentIntent(pendingIntent).setPriority(NotificationCompat.PRIORITY_HIGH);

        /*NotificationManager notificationManager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);*/

        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(IntelehealthApplication.getAppContext());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CharSequence name = "Default Channel";
            String description = "Default Channel description";
            int importance = NotificationManager.IMPORTANCE_DEFAULT;
            NotificationChannel channel = new NotificationChannel(channelId, name, importance);
            channel.setDescription(description);
            // Register the channel with the system; you can't change the importance
            // or other notification behaviors after this
            notificationManager.createNotificationChannel(channel);
        }

        notificationManager.notify(100, notificationBuilder.build());

    }

    private static boolean checkVisitEncounterReachToLimitForStage1(String encounterTypeName) {
        if (!encounterTypeName.toLowerCase().contains("stage") && !encounterTypeName.toLowerCase().contains("hour"))
            return false;
        String[] parts = encounterTypeName.toLowerCase().replaceAll("stage", "").replaceAll("hour", "").split("_");
        if (parts.length != 3) return false;
        int stageNumber = Integer.parseInt(parts[0]);
        int hourNumber = Integer.parseInt(parts[1]);
        int cardNumber = Integer.parseInt(parts[2]);

        return stageNumber == 1 && hourNumber == 15 && cardNumber == 2;
    }

    private static long convertUtcToMillis(String lastTime) {

        SimpleDateFormat sdf =
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());

        sdf.setTimeZone(TimeZone.getTimeZone("UTC")); // IMPORTANT

        try {
            Date date = sdf.parse(lastTime);
            if (date != null) {
                return date.getTime();
            }
        } catch (Exception e) {
            Log.e(TAG, "Date parse error: " + lastTime, e);
        }

        return 0;
    }
}
