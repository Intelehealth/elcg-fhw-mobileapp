package org.intelehealth.ezazi.partogram;

import static org.intelehealth.ezazi.partogram.PartogramConstants.STAGE_1;
import static org.intelehealth.ezazi.partogram.PartogramConstants.STAGE_3;
import static org.intelehealth.ezazi.partogram.PartogramConstants.TIMELINE_MODE;
import static org.intelehealth.ezazi.utilities.SupportUtils.enableProperPadding;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.core.content.IntentCompat;
import androidx.lifecycle.LifecycleCoroutineScope;
import androidx.lifecycle.LifecycleOwnerKt;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.Gson;

import org.intelehealth.ezazi.utilities.AppRegion;
import org.intelehealth.ezazi.R;
import org.intelehealth.ezazi.activities.epartogramActivity.EpartogramViewActivity;
import org.intelehealth.ezazi.activities.epartogramActivity.OfflineEPartogramViewActivity;
import org.intelehealth.ezazi.activities.homeActivity.VisitAlertBridge;
import org.intelehealth.ezazi.activities.splash_activity.SplashActivity;
import org.intelehealth.ezazi.activities.visitSummaryActivity.TimelineVisitSummaryActivity;
import org.intelehealth.ezazi.app.AppConstants;
import org.intelehealth.ezazi.app.IntelehealthApplication;
import org.intelehealth.ezazi.database.dao.EncounterDAO;
import org.intelehealth.ezazi.database.dao.ObsDAO;
import org.intelehealth.ezazi.database.dao.PatientsDAO;
import org.intelehealth.ezazi.database.dao.VisitAttributeListDAO;
import org.intelehealth.ezazi.database.dao.VisitsDAO;
import org.intelehealth.ezazi.models.ActivePatientModel;
import org.intelehealth.ezazi.models.dto.EncounterDTO;
import org.intelehealth.ezazi.models.dto.ObsDTO;
import org.intelehealth.ezazi.optimized_sync.network.NetworkStatus;
import org.intelehealth.ezazi.partogram.adapter.PartogramQueryListingAdapter;
import org.intelehealth.ezazi.partogram.model.Medicine;
import org.intelehealth.ezazi.partogram.model.ParamInfo;
import org.intelehealth.ezazi.partogram.model.PartogramItemData;
import org.intelehealth.ezazi.partogram.model.ValidatePartogramFields;
import org.intelehealth.ezazi.partogram.utils.DataCaptureGenericRadioFieldHandler;
import org.intelehealth.ezazi.partogram.utils.ValidationConstants;
import org.intelehealth.ezazi.partogram.utils.ValidateStage3Fields;
import org.intelehealth.ezazi.stage3.Utils.DeliveryDetailsConcept;
import org.intelehealth.ezazi.stage3.postpartum.OfflineStage3ViewActivity;
import org.intelehealth.ezazi.stage3.postpartum.ViewPostPartumReportActivity;
import org.intelehealth.ezazi.syncModule.SyncUtils;
import org.intelehealth.ezazi.ui.dialog.AppDialogUtils;
import org.intelehealth.ezazi.ui.shared.BaseActionBarActivity;
import org.intelehealth.ezazi.ui.dialog.ConfirmationDialogFragment;
import org.intelehealth.ezazi.ui.dialog.SingleChoiceDialogFragment;
import org.intelehealth.ezazi.ui.dialog.model.SingChoiceItem;
import org.intelehealth.ezazi.ui.rtc.activity.EzaziChatActivity;
import org.intelehealth.ezazi.ui.rtc.activity.EzaziVideoCallActivity;
import org.intelehealth.ezazi.ui.rtc.call.CallInitializer;
import org.intelehealth.ezazi.ui.visit.model.LabourInfo;
import org.intelehealth.ezazi.utilities.DateAndTimeUtils;
import org.intelehealth.ezazi.utilities.InternetDialogHelper;
import org.intelehealth.ezazi.utilities.NetworkConnection;
import org.intelehealth.ezazi.utilities.SessionManager;
import org.intelehealth.ezazi.utilities.UuidDictionary;
import org.intelehealth.ezazi.utilities.exception.DAOException;
import org.intelehealth.klivekit.model.RtcArgs;
import org.intelehealth.klivekit.socket.SocketManager;
import org.intelehealth.klivekit.utils.DateTimeUtils;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import kotlin.Unit;

public class PartogramDataCaptureActivity extends BaseActionBarActivity {
    private static final String TAG = "PartogramDataCaptureAct";
    private Button mSaveTextView, mEpartogramTextView;
    private RecyclerView mRecyclerView;
    private String mVisitUUID = "";
    private String mEncounterUUID = "";
    private String mEncounterNameUUID = "";
    private String mPatientUuid = "", mPatientName = "";
    private static final int HOURLY = 0;
    private static final int HALF_HOUR = 1;
    private static final int FIFTEEN_MIN = 2;
    //    private static final int STAGE_1 = 1;
//    private static final int STAGE_2 = 2;
    private int mQueryFor = HOURLY;
    private List<PartogramItemData> mItemList = new ArrayList<PartogramItemData>();
    private int mStageNumber = STAGE_1;

    private PartogramConstants.AccessMode accessMode;

    private Context context;
    private static final int FIVE_HOURLY = 4;
    private String encounterName = "";
    private String encounterType = "";
    private boolean isSynced = false;
    private VisitAttributeListDAO visitAttributeListDAO;
    private DataCaptureGenericRadioFieldHandler radioHandler;
    private boolean isLiveBirth = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_partogram_data_capture_ezazi);
        setupActionBar();
        visitAttributeListDAO = new VisitAttributeListDAO();
        enableProperPadding(PartogramDataCaptureActivity.this);
        mSaveTextView = findViewById(R.id.btnSave);
        mEpartogramTextView = findViewById(R.id.btnView);
        mRecyclerView = findViewById(R.id.rvQuery);
        mVisitUUID = getIntent().getStringExtra("visitUuid");
        mEncounterUUID = getIntent().getStringExtra("encounterUuid");
        mPatientName = getIntent().getStringExtra("name");
        mPatientUuid = getIntent().getStringExtra("patientUuid");
        mStageNumber = getIntent().getIntExtra("stage", STAGE_1);
        mQueryFor = getIntent().getIntExtra("type", 0);
        encounterName = getIntent().getStringExtra("encounterName");
        encounterType = getIntent().getStringExtra("encounterType");

        radioHandler = new DataCaptureGenericRadioFieldHandler();

        accessMode = (PartogramConstants.AccessMode) getIntent().getSerializableExtra(TIMELINE_MODE);
        context = PartogramDataCaptureActivity.this;
        if (accessMode != PartogramConstants.AccessMode.WRITE) {
            String title = accessMode == PartogramConstants.AccessMode.EDIT ? "Edit : History Collection" : "History Collection";
            getSupportActionBar().setTitle(title);
            mSaveTextView.setText(accessMode == PartogramConstants.AccessMode.EDIT ? "Update" : "Save");
        }

        Log.v("k2visitUuid", mVisitUUID);
        Log.v("k2EncounterUUID", mEncounterUUID);
        Log.v("k2StageNumber", String.valueOf(mStageNumber));
        Log.v("k2QueryFor", String.valueOf(mQueryFor));
        Log.d(TAG, "k2onCreate: kz encountername : " + encounterName);
        Log.d(TAG, "k2onCreate: kz encounterType : " + encounterType);

        mRecyclerView.setLayoutManager(new LinearLayoutManager(this, RecyclerView.VERTICAL, false));

        if (mStageNumber == 3) {
            prepareDataForStage3();
        } else {
            if (mQueryFor == HOURLY) {
                prepareDataForHourly();
            } else if (mQueryFor == HALF_HOUR) {
                prepareDataForHalfHourly();
            } else if (mQueryFor == FIFTEEN_MIN) {
                prepareDataForFifteenMins();
            }
        }

        mSaveTextView.setOnClickListener(v -> {
            try {
                saveObs();
            } catch (DAOException e) {
                throw new RuntimeException(e);
            }
        });

        mSaveTextView.setEnabled(accessMode != PartogramConstants.AccessMode.READ);

/*
        mEpartogramTextView.setOnClickListener(v -> {

            boolean doesVisitHasData = new ObsDAO().getObsCountForVisit(mVisitUUID);
            if (!doesVisitHasData) {
                showNoDataDialogForViewLcg(getString(R.string.no_data_for_view_lcg_title), getString(R.string.no_data_for_view_lcg_body));
                return;
            }

            if (NetworkConnection.isOnline(getApplication())) {

                DisplayMetrics metrics = new DisplayMetrics();
                getWindowManager().getDefaultDisplay().getMetrics(metrics);

                int widthPixels = metrics.widthPixels;
                int heightPixels = metrics.heightPixels;

                float scaleFactor = metrics.density;

                float widthDp = widthPixels / scaleFactor;
                float heightDp = heightPixels / scaleFactor;

                float smallestWidth = Math.min(widthDp, heightDp);
                Log.v("epartog", "smallest width: " + smallestWidth);

            */
/*if (smallestWidth >= 720) { // 8inch = 720 and 7inch == 600
                //Device is a 8" tablet
                // Call webview here...
                Intent intent = new Intent(this, EpartogramViewActivity.class);
                intent.putExtra("patientuuid", mPatientUuid);
                intent.putExtra("visituuid", mVisitUUID);
                startActivity(intent);
            }
            else {
                DialogUtils dialogUtils = new DialogUtils();
                dialogUtils.showOkDialog(PartogramDataCaptureActivity.this, "",
                        context.getString(R.string.this_option_available_tablet_device) *//*
*/
/*+ ": " + dpi*//*
*/
/*, context.getString(R.string.ok));
            }*//*


//            boolean isTablet = getResources().getBoolean(R.bool.isTablet);
//            if (isTablet) {

                Intent intent;
                if (NetworkConnection.isOnline(PartogramDataCaptureActivity.this)) {
                    intent = new Intent(this, EpartogramViewActivity.class);
                } else {
                    intent = new Intent(context, OfflineEPartogramViewActivity.class);
                }

                intent.putExtra("patientuuid", mPatientUuid);
                intent.putExtra("visituuid", mVisitUUID);
                startActivity(intent);
//            } else {
//                new ConfirmationDialogFragment.Builder(this).content(getString(R.string.this_option_available_tablet_device)).positiveButtonLabel(R.string.ok).hideNegativeButton(true).build().show(getSupportFragmentManager(), "ConfirmationDialogFragment");
//            }

//            int dpi = context.getResources().getConfiguration().densityDpi;
//            Log.i("Timeline", "Screen size in DP: " + dpi);
//            if(dpi > 600) {
//                Intent intent = new Intent(this, Epartogram.class);
//                intent.putExtra("patientuuid", mPatientUuid);
//                intent.putExtra("visituuid", mVisitUUID);
//                startActivity(intent);
//            }
//            else {
//                Toast.makeText(context, R.string.this_option_available_tablet_device, Toast.LENGTH_SHORT).show();
//            }
            } else {
                InternetDialogHelper.showNoInternetDialog(PartogramDataCaptureActivity.this);
            }

        });
*/

        mEpartogramTextView.setOnClickListener(v -> {
            boolean doesVisitHasData = new ObsDAO().getObsCountForVisit(mVisitUUID);
            if (!doesVisitHasData) {
                showNoDataDialogForViewLcg(
                        getString(R.string.no_data_for_view_lcg_title),
                        getString(R.string.no_data_for_view_lcg_body));
                return;
            }

            if (mStageNumber == 3) { // postpartum stage
                showPostpartumReport();
            } else {
                showEpartogramView();
            }
        });
        Button btnChat = findViewById(R.id.btnFlipCamera);
        btnChat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean isInternetAvailable = InternetDialogHelper.checkInternetOrShow(PartogramDataCaptureActivity.this);
                if (isInternetAvailable) {
                    showDoctorSelectionDialog(true);
                }
//                EncounterDAO encounterDAO = new EncounterDAO();
//                EncounterDTO encounterDTO = encounterDAO.getEncounterByVisitUUIDLimit1(mVisitUUID);
//                RTCConnectionDAO rtcConnectionDAO = new RTCConnectionDAO();
//                RTCConnectionDTO rtcConnectionDTO = rtcConnectionDAO.getByVisitUUID(mVisitUUID);
//                Intent chatIntent = new Intent(PartogramDataCaptureActivity.this, EzaziChatActivity.class);
//                chatIntent.putExtra("patientName", mPatientName);
//                chatIntent.putExtra("visitUuid", mVisitUUID);
//                chatIntent.putExtra("patientUuid", mPatientUuid);
//                chatIntent.putExtra("fromUuid", /*sessionManager.getProviderID()*/ encounterDTO.getProvideruuid()); // provider uuid
//                chatIntent.putExtra("isForVideo", false);
//                if (rtcConnectionDTO != null) {
//                    try {
//                        JSONObject jsonObject = new JSONObject(rtcConnectionDTO.getConnectionInfo());
//                        chatIntent.putExtra("toUuid", jsonObject.getString("toUUID")); // assigned doctor uuid
//                    } catch (JSONException e) {
//                        e.printStackTrace();
//                    }
//
//                } else {
//                    chatIntent.putExtra("toUuid", ""); // assigned doctor uuid
//                }
//                startActivity(chatIntent);
            }
        });
        Button btnVideoCall = findViewById(R.id.btnVideoOnOff);
        btnVideoCall.setVisibility(AppRegion.showsVideoCall() ? View.VISIBLE : View.GONE);
        btnVideoCall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean isInternetAvailable = InternetDialogHelper.checkInternetOrShow(PartogramDataCaptureActivity.this);
                if (isInternetAvailable) {
                    showDoctorSelectionDialog(false);
                }
//                EncounterDAO encounterDAO = new EncounterDAO();
//                EncounterDTO encounterDTO = encounterDAO.getEncounterByVisitUUIDLimit1(mVisitUUID);
////                RTCConnectionDAO rtcConnectionDAO = new RTCConnectionDAO();
////                RTCConnectionDTO rtcConnectionDTO = rtcConnectionDAO.getByVisitUUID(mVisitUUID);
//                Intent in = new Intent(PartogramDataCaptureActivity.this, EzaziVideoCallActivity.class);
//                String roomId = mPatientUuid;
//                String doctorName = "";
//                String nurseId = encounterDTO.getProvideruuid();
//                in.putExtra("roomId", roomId);
//                in.putExtra("isInComingRequest", false);
//                in.putExtra("doctorname", doctorName);
//                in.putExtra("nurseId", nurseId);
//                in.putExtra("startNewCall", true);
//
//                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
//                    in.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
//                }
//                int callState = ((TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE)).getCallState();
//                if (callState == TelephonyManager.CALL_STATE_IDLE) {
//                    startActivity(in);
//                }
            }
        });

    }

    private void showNoDataDialogForViewLcg(String title, String message) {
        AppDialogUtils.showSingleButtonDialog(
                this,
                title,
                message,
                getString(R.string.ok),
                () -> {
                    return null;
                }
        );
    }

    private void showDoctorSelectionDialog(boolean isChat) {
        LinkedList<SingChoiceItem> choiceItems = CallInitializer.getDoctorsDetails(mPatientUuid, mVisitUUID);

        SingleChoiceDialogFragment dialog = new SingleChoiceDialogFragment.Builder(this)
                .title(R.string.select_doctor)
                .content(choiceItems)
                .build();

        dialog.setListener(item -> {
            if (isChat) startChatActivity(item);
            else startVideoCallActivity(item);
        });

        dialog.show(getSupportFragmentManager(), dialog.getClass().getCanonicalName());
    }

    private void startChatActivity(SingChoiceItem item) {
        if (SocketManager.getInstance().checkUserIsOnline(item.getItemId())) {
            RtcArgs args = new RtcArgs();
            args.setPatientName(mPatientName);
            args.setPatientId(mPatientUuid);
            args.setVisitId(mVisitUUID);
            args.setNurseId(new SessionManager(getApplicationContext()).getProviderID());
            args.setDoctorUuid(item.getItemId());
            EzaziChatActivity.startChatActivity(this, args);
        } else Toast.makeText(this, item.getItem() + " is offline ", Toast.LENGTH_SHORT).show();
    }

    private void startVideoCallActivity(SingChoiceItem item) {
        if (SocketManager.getInstance().checkUserIsOnline(item.getItemId())) {
            SessionManager sessionManager = new SessionManager(this);
            Toast.makeText(this, item.getItem(), Toast.LENGTH_LONG).show();
            Log.v(TAG, "doctors  - " + item.getItem());
            EncounterDTO encounterDTO = new EncounterDAO().getEncounterByVisitUUIDLimit1(mVisitUUID);
            RtcArgs args = new RtcArgs();
            try {
                String patientOpenMrsId = new PatientsDAO().getOpenmrsId(mPatientUuid);
                args.setPatientOpenMrsId(patientOpenMrsId);
            } catch (DAOException e) {
                throw new RuntimeException(e);
            }

            String nurseId = encounterDTO.getProvideruuid();
            String roomId = mPatientUuid;

            args.setVisitId(mVisitUUID);
            args.setPatientId(mPatientUuid);
            args.setPatientPersonUuid(mPatientUuid);
            args.setPatientName(mPatientName);
            args.setDoctorName(item.getItem());
            args.setDoctorUuid(item.getItemId());
            args.setIncomingCall(false);
            args.setNurseId(nurseId);
            args.setNurseName(sessionManager.getChwname());
            args.setRoomId(roomId);
            new CallInitializer(args).initiateVideoCall(args1 -> EzaziVideoCallActivity.startVideoCallActivity(PartogramDataCaptureActivity.this, args1));
        } else {
            Toast.makeText(this, item.getItem() + " is offline", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected int getScreenTitle() {
        return R.string.observations;
    }


    private void saveObs() throws DAOException {

        // Stage 3 Validation (ONLY for Stage 3)
        if (mStageNumber == PartogramConstants.STAGE_3) {
            ValidateStage3Fields.ValidationResult result = ValidateStage3Fields.INSTANCE.validatePostpartumMonitoringFromParams(PartogramDataCaptureActivity.this, mItemList, isLiveBirth);

            if (!result.isValid()) {
                // Format error message with parameters
                String message;
                Object[] args = result.getErrorArgs();
                if (args != null && args.length > 0) {
                    message = getString(result.getErrorMessageRes(), args);
                } else {
                    message = getString(result.getErrorMessageRes());
                }
                showErrorDialogForValidations(message);
                return;
            }
        }

        ObsDAO obsDAO = new ObsDAO();

        // validation
        Log.v("PartogramDatadddd", new Gson().toJson(mItemList));
        List<ObsDTO> obsDTOList = new ArrayList<>();
        String systolicBp = null;
        String diastolicBp = null;
        boolean isValidIVFluid = true;
        boolean isValidOxytocin = true;
        boolean isValidMedicine = true;
        boolean isValidBaselineFHR = true;
        boolean isValidPulse = true;
        boolean isValidSystolicBP = true;
        boolean isValidDiastolicBP = true;
        boolean isValidTemperature = true;
        boolean isValidDuration = true;
        boolean isValidPlan = true;

        List<String> voidedMedicines = new ArrayList<>();
        //List<String> voidedPlans = new ArrayList<>();

        for (int i = 0; i < mItemList.size(); i++) {
            for (int j = 0; j < mItemList.get(i).getParamInfoList().size(); j++) {
                ParamInfo info = mItemList.get(i).getParamInfoList().get(j);

                Log.v("PartogramDataddddkk", new Gson().toJson(info));

                if (!info.getParamName().equalsIgnoreCase("Initial")) {

                    if (info.getParamName().equalsIgnoreCase(PartogramConstants.Params.SYSTOLIC_BP.value)) {
                        systolicBp = info.getCapturedValue();
                    }

                    if (info.getParamName().equalsIgnoreCase(PartogramConstants.Params.DIASTOLIC_BP.value)) {
                        diastolicBp = info.getCapturedValue();
                    }

                  /*  if (info.getConceptUUID().equals(UuidDictionary.IV_FLUIDS)) {
                        isValidIVFluid = info.isValidJson();
                    }*/

                  /*  if (info.getConceptUUID().equals(UuidDictionary.OXYTOCIN_UL_DROPS_MIN)) {
                        isValidOxytocin = info.isValidJson();
                    }*/
                    if (info.getConceptUUID().equals(UuidDictionary.BASELINE_FHR)) {
                        isValidBaselineFHR = ValidatePartogramFields.isValidParameter(info.getCapturedValue(), UuidDictionary.BASELINE_FHR);
                    }
                    if (info.getConceptUUID().equals(UuidDictionary.PULSE)) {
                        isValidPulse = ValidatePartogramFields.isValidParameter(info.getCapturedValue(), UuidDictionary.PULSE);
                    }
                    if (info.getConceptUUID().equals(UuidDictionary.SYSTOLIC_BP)) {
                        isValidSystolicBP = ValidatePartogramFields.isValidSystolicBP(info.getCapturedValue());
                    }
                    if (info.getConceptUUID().equals(UuidDictionary.DIASTOLIC_BP)) {
                        isValidDiastolicBP = ValidatePartogramFields.isValidDiastolicBP(systolicBp, diastolicBp);
                    }
                    if (info.getConceptUUID().equals(UuidDictionary.TEMPERATURE)) {
                        isValidTemperature = ValidatePartogramFields.isValidParameter(info.getCapturedValue(), UuidDictionary.TEMPERATURE);
                    }
                    if (info.getConceptUUID().equals(UuidDictionary.DURATION_OF_CONTRACTION)) {
                        isValidDuration = ValidatePartogramFields.isValidParameter(info.getCapturedValue(), UuidDictionary.DURATION_OF_CONTRACTION);
                    }

                    //plan and assessment
                    //plan and assessment
                    if (info.getConceptUUID().equals(UuidDictionary.MEDICINE)) {
                        isValidMedicine = info.isValidMedicine();
                        boolean isNoSelected = info.getCheckedRadioOption() == ParamInfo.RadioOptions.NO;

                        if (isValidMedicine && !isNoSelected) {
                            obsDTOList.addAll(info.getMedicinesObsList(mEncounterUUID,
                                    new SessionManager(this).getCreatorID()));
                        } else if (isNoSelected) {
                            // User explicitly selected "No" — save it instead of leaving the response blank
                            obsDTOList.add(createNoResponseObs(info));
                        }

                        // Append, don't reassign: Oxytocin is processed before Medicine and may
                        // already have staged rows to void
                        voidedMedicines.addAll(info.getVoidedMedicineUuid());

                        // Transition No -> Yes: a previously saved "No" obs must be voided,
                        // otherwise the encounter carries both "No" and medicines
                        if (!isNoSelected && accessMode == PartogramConstants.AccessMode.EDIT) {
                            String staleNoUuid = findExistingNoObsUuid(info.getConceptUUID());
                            if (staleNoUuid != null && !voidedMedicines.contains(staleNoUuid)) {
                                voidedMedicines.add(staleNoUuid);
                            }
                        }
                    } else if (info.getConceptUUID().equals(UuidDictionary.PLAN)) {
                        obsDTOList.addAll(info.getPlansObsList(mEncounterUUID,
                                new SessionManager(this).getCreatorID()));
                    } else if (info.getConceptUUID().equals(UuidDictionary.ASSESSMENT)) {
                        if(mStageNumber == PartogramConstants.STAGE_3){
                            info.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                            ObsDTO obsDTO = buildObservation(info);

                            String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                            obsDTO.setUuid(uuid);

                            // uuid not null → update; null → insert (same pattern as other fields)
                            if (uuid != null && !uuid.isEmpty()) {
                                obsDTOList.add(obsDTO);
                            } else {
                                obsDTOList.add(obsDTO);
                            }
                        }else{
                            obsDTOList.addAll(info.getAssessmentsObsList(mEncounterUUID, new SessionManager(this).getCreatorID()));
                        }
                    } else if (info.getConceptUUID().equals(UuidDictionary.OXYTOCIN_UL_DROPS_MIN)) {
                        boolean isNoSelected = info.getCheckedRadioOption() == ParamInfo.RadioOptions.NO;

                        if (isNoSelected) {
                            // Radio at default/"No" — save an explicit "No" obs, same pattern as Medicine
                            obsDTOList.add(createNoResponseObs(info));
                            // Transition Yes -> No: void the previously saved values, otherwise the
                            // encounter carries both and they reappear when "Yes" is selected again
                            if (accessMode == PartogramConstants.AccessMode.EDIT) {
                                voidedMedicines.addAll(findExistingValueObsUuids(info.getConceptUUID()));
                            }
                        } else {
                            isValidOxytocin = info.isValidJson();
                            String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                            ObsDTO obs = buildOxytocinIvFluidData(uuid, info);

                            if (isValidOxytocin) {
                                boolean isExist = obsDAO.isOxytocinByHWExistInDb(mEncounterUUID, info.getMedication().toJson());
                                if (!isExist && info.getCapturedValue() != null && !info.getCapturedValue().isEmpty()) {
                                    obs.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                                    obsDTOList.add(obs);
                                }
                            }

                            // Transition No -> Yes: void a previously saved "No" obs, same pattern as Medicine
                            if (accessMode == PartogramConstants.AccessMode.EDIT) {
                                String staleNoUuid = findExistingNoObsUuid(info.getConceptUUID());
                                if (staleNoUuid != null && !voidedMedicines.contains(staleNoUuid)) {
                                    voidedMedicines.add(staleNoUuid);
                                }
                            }
                        }

                    } else if (info.getConceptUUID().equals(UuidDictionary.IV_FLUIDS)) {
                        boolean isNoSelected = info.getCheckedRadioOption() == ParamInfo.RadioOptions.NO;

                        if (isNoSelected) {
                            // Radio at default/"No" — save an explicit "No" obs, same pattern as Medicine
                            obsDTOList.add(createNoResponseObs(info));
                            // Transition Yes -> No: void the previously saved values, otherwise the
                            // encounter carries both and they reappear when "Yes" is selected again
                            if (accessMode == PartogramConstants.AccessMode.EDIT) {
                                voidedMedicines.addAll(findExistingValueObsUuids(info.getConceptUUID()));
                            }
                        } else {
                            isValidIVFluid = info.isValidJson();
                            String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                            ObsDTO obs = buildOxytocinIvFluidData(uuid, info);

                            if (isValidIVFluid) {
                                boolean isExist = obsDAO.isIvFluidByHWExistInDb(mEncounterUUID, info.getMedication().toJson());
                                if (!isExist && info.getCapturedValue() != null && !info.getCapturedValue().isEmpty()) {
                                    obs.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                                    obsDTOList.add(obs);
                                }
                            }

                            // Transition No -> Yes: void a previously saved "No" obs, same pattern as Medicine
                            if (accessMode == PartogramConstants.AccessMode.EDIT) {
                                String staleNoUuid = findExistingNoObsUuid(info.getConceptUUID());
                                if (staleNoUuid != null && !voidedMedicines.contains(staleNoUuid)) {
                                    voidedMedicines.add(staleNoUuid);
                                }
                            }
                        }

                    } else if (PartogramConstants.DROPDOWN_MULTI_SELECT_TYPE
                            .equalsIgnoreCase(info.getParamDateType())) {

                        // Multi-select: save exactly like a plain text obs.
                        // capturedValue already holds the serialised comma-separated string.
                        //if (!TextUtils.isEmpty(info.getCapturedValue())) {
                        info.setCreatedDate(
                                DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                        ObsDTO obsDTO = buildObservation(info);

                        String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                        obsDTO.setUuid(uuid);

                        // uuid not null → update; null → insert (same pattern as other fields)
                        if (uuid != null && !uuid.isEmpty()) {
                            obsDTOList.add(obsDTO);
                        } else {
                            obsDTOList.add(obsDTO);
                        }
                        //}
                    } else if (PartogramConstants.RADIO_SELECT_TYPE.equalsIgnoreCase(info.getParamDateType())) {
                        if (UuidDictionary.ONGOING_COMPLICATIONS_MOTHER.equals(info.getConceptUUID())
                                || UuidDictionary.ONGOING_COMPLICATIONS_NEWBORN.equals(info.getConceptUUID())) {

                            String capturedJson = info.getCapturedValue();
                            if (!TextUtils.isEmpty(capturedJson)) {
                                info.setCreatedDate(
                                        DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                                ObsDTO obsDTO = buildObservation(info);
                                // buildObservation sets value = info.getCapturedValue()
                                // which is already the JSON string — store it as-is.
                                String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                                obsDTO.setUuid(uuid);
                                obsDTOList.add(obsDTO);
                            }
                            // skip the generic radio handling below
                            continue; // (use 'break' if this is inside a switch; use label if needed)
                        } else {
                            // addGeneralRadioValuesOrNormalObs(info, obsDAO, mEncounterUUID, obsDTOList);
                            String value = info.getCapturedValue();
                            ObsDTO obsDTOData = buildObservation(info);
                            String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                            obsDTOData.setUuid(uuid);
                            if (value != null && !value.isEmpty()) {

                                if (value.equalsIgnoreCase("Yes") || value.equalsIgnoreCase("Y")) {
                                    obsDTOData.setValue("Y");
                                } else if (value.equalsIgnoreCase("No") || value.equalsIgnoreCase("N")) {
                                    obsDTOData.setValue("N");
                                } else {
                                    obsDTOData.setValue(value);
                                }
                                if (uuid != null && !uuid.isEmpty()) {
                                    obsDTOList.add(obsDTOData);
                                } else {
                                    if (info.getCapturedValue() != null && !info.getCapturedValue().isEmpty()) {
                                        obsDTOList.add(obsDTOData);
                                    }
                                }
                            }
                        }
                    } else {
                        //  EXISTING NORMAL EDITTEXT FLOW
                        info.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));

                        ObsDTO obsDTOData = buildObservation(info);

                        String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                        obsDTOData.setUuid(uuid);

                        if (uuid != null && !uuid.isEmpty()) {
                            obsDTOList.add(obsDTOData);
                        } else {
                            if (info.getCapturedValue() != null && !info.getCapturedValue().isEmpty()) {
                                obsDTOList.add(obsDTOData);
                            }
                        }
                    }
                     /*else {
                        info.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));
                        ObsDTO obsDTOData = buildObservation(info);

                        String uuid = obsDAO.getObsuuid(mEncounterUUID, info.getConceptUUID());
                        obsDTOData.setUuid(uuid);

                        if (uuid != null && !uuid.isEmpty()) {
                            //update
                            obsDTOList.add(obsDTOData);

                        } else {
                            //insert
                            if (info.getCapturedValue() != null && !info.getCapturedValue().isEmpty()) {
                                obsDTOList.add(obsDTOData);
                            }
                        }
                    }*/
                }
            }
        }

      /*  if (obsDTOList.isEmpty()) {
           showErrorDialog(R.string.please_enter_field_value);

        } *//*else if (systolicBp != null && systolicBp.length() > 0
                && (diastolicBp == null || diastolicBp.length() == 0)) {
            showErrorDialog(R.string.error_diastolic_require);
        } *//* else*/

        if (!isValidOxytocin) {
            showErrorDialog(R.string.error_oxytocin);
        } else if (!isValidIVFluid) {
            showErrorDialog(R.string.error_iv_fluid);
        } else if (!isValidMedicine) {
            showErrorDialog(R.string.error_medicine);
        } else if (!isValidBaselineFHR) {
            showErrorDialogForValidations(getString(R.string.baseline_fhr_err, AppConstants.MINIMUM_BASELINE_FHR, AppConstants.MAXIMUM_BASELINE_FHR));
        } else if (!isValidPulse && mStageNumber != PartogramConstants.STAGE_3) {
            showErrorDialogForValidations(getString(R.string.pulse_err, ValidationConstants.WOMAN_PULSE_MIN, ValidationConstants.WOMAN_PULSE_MAX));
        } else if (!isValidSystolicBP && mStageNumber != PartogramConstants.STAGE_3) {
            //showErrorDialog(R.string.systolic_bp_range);
            showErrorDialogForValidations(getString(R.string.systolic_bp_range_toast_err,  ValidationConstants.WOMAN_SYSTOLIC_BP_MIN, ValidationConstants.WOMAN_SYSTOLIC_BP_MAX));

        } else if (!isValidDiastolicBP && mStageNumber != PartogramConstants.STAGE_3) {
            // showErrorDialog(R.string.diastolic_bp_range);
            showErrorDialogForValidations(getString(R.string.diastolic_bp_range_toast_err,  ValidationConstants.WOMAN_DIASTOLIC_BP_MIN, ValidationConstants.WOMAN_DIASTOLIC_BP_MAX));

        } else if (!isValidTemperature && mStageNumber != PartogramConstants.STAGE_3) {
            showErrorDialogForValidations(getString(R.string.temp_error_new, ValidationConstants.WOMAN_TEMPERATURE_MIN, ValidationConstants.WOMAN_TEMPERATURE_MAX));
        } else if (!isValidDuration) {
            showErrorDialogForValidations(getString(R.string.contraction_duration_err, AppConstants.MINIMUM_CONTRACTION_DURATION, AppConstants.MAXIMUM_CONTRACTION_DURATION));
        } else {

            try {
                if (accessMode == PartogramConstants.AccessMode.EDIT) {
                    if (obsDTOList != null && obsDTOList.size() > 0) {
                        Log.d(TAG, "saveObs: obsDTOList size: " + obsDTOList.size());
                        //new logic
                        for (int i = 0; i < obsDTOList.size(); i++) {
                            ObsDTO obsDTO = obsDTOList.get(i);
                            if (obsDTO.getUuid() != null) {
                                obsDAO.updateObs(obsDTO);
                            } else {
                                obsDAO.insertObs(obsDTO);
                            }
                        }
                        List<String> voidableUuids = withoutWrittenRows(voidedMedicines, obsDTOList);
                        if (voidableUuids.size() > 0) {
                            obsDAO.markedAsVoidedObsToDb(voidableUuids);
                        }
                    }
                } else {
                    if (obsDTOList != null && obsDTOList.size() > 0) {
                        obsDAO.insertObsToDb(obsDTOList, TAG);
                    }
                }
                new EncounterDAO().updateEncounterSync("false", mEncounterUUID);

                //Changes for EZ-657 here
                // 1 Calculate risk factor here
                // 2 Update in visit attribute table
                LifecycleCoroutineScope scope = LifecycleOwnerKt.getLifecycleScope(this);
                ActivePatientModel activePatientModel = new ActivePatientModel();
                activePatientModel.setUuid(mVisitUUID);
                activePatientModel.setLatestEncounterId(mEncounterUUID);
                List<ActivePatientModel> visits = new ArrayList<>();
                visits.add(activePatientModel);
                VisitAlertBridge.processVisits(scope, visits, result -> {
                    long updated = -1;
                    Log.d("kaveririskcheck", "saveObs: result : "+String.valueOf(result.get(0).getAlertFlagTotal()));
                    if (result != null && !result.isEmpty()) {
                        updated = visitAttributeListDAO.upsertVisitAttribute(mVisitUUID, UuidDictionary.VISIT_RISK, String.valueOf(result.get(0).getAlertFlagTotal()));
                    }
                    try {
                        new VisitsDAO().updateVisitSync(mVisitUUID, "false");
                        visitAttributeListDAO.markVisitAsRead(mVisitUUID);
                    } catch (DAOException e) {
                        e.printStackTrace();
                        throw new RuntimeException(e);
                    }
                    SyncUtils syncUtils = new SyncUtils();
                    if (updated > 0) {
                        boolean isSynced = syncUtils.syncForeground("visitSummary");
                        showToast(isSynced);
                    } else {
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            boolean isSynced = syncUtils.syncForeground("visitSummary");
                            showToast(isSynced);
                        }, 500);
                    }
                    finish();

                    return Unit.INSTANCE;
                });

                /*
                VisitAlertBridge.processVisits(scope, visits, result -> {
                            //showOnHomeScreen(result);
                            // activePatientModel.setAlertFlagTotal(res);
                            if(result!=null){
                                long updated = new VisitAttributeListDAO().upsertVisitAttribute(mVisitUUID, UuidDictionary.VISIT_RISK, String.valueOf(result.get(0).getAlertFlagTotal()));
                            }
                    return Unit.INSTANCE;
                        }
                );

                new VisitsDAO().updateVisitSync(mVisitUUID, "false");
                new VisitAttributeListDAO().markVisitAsRead(mVisitUUID);
                SyncUtils syncUtils = new SyncUtils();
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                         isSynced = syncUtils.syncForeground("visitSummary");
                    }
                }, 400);
                if (isSynced) {
                    Toast.makeText(this, "Data uploaded successfully!", Toast.LENGTH_SHORT).show();
                    // AppConstants.notificationUtils.DownloadDone(getString(R.string.visit_data_upload), getString(R.string.visit_uploaded_successfully), 3, PartogramDataCaptureActivity.this);
                    // finish();
                } else {
                    Toast.makeText(this, "Unable to upload the data!", Toast.LENGTH_SHORT).show();
                }*/
                finish();

            } catch (DAOException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * Drops every uuid that this same save also writes to, so a row can never be updated and then
     * voided in one pass.
     *
     * IV fluids and oxytocin store the explicit "No" answer on the same concept uuid as the real
     * payload, so getObsuuid() resolves the payload write onto the very row findExistingNoObsUuid()
     * stages for voiding. Voiding runs after the update loop, so without this filter the row ends up
     * holding the correct reading with voided='1' and disappears from the screen and from the server.
     * Medicine is unaffected: its medicines are separate rows, so the stale "No" uuid is never a write
     * target and is still voided.
     */
    private List<String> withoutWrittenRows(List<String> voidedUuids, List<ObsDTO> writtenObs) {
        Set<String> writtenUuids = new HashSet<>();
        for (ObsDTO obs : writtenObs) {
            if (obs.getUuid() != null && !obs.getUuid().isEmpty()) {
                writtenUuids.add(obs.getUuid());
            }
        }

        List<String> voidable = new ArrayList<>();
        for (String uuid : voidedUuids) {
            if (uuid != null && !uuid.isEmpty() && !writtenUuids.contains(uuid)) {
                voidable.add(uuid);
            }
        }
        return voidable;
    }

    /**
     * Builds an obs recording an explicit "No" for the medicine question, so the
     * response is transmitted instead of being omitted. Mirrors buildObservation()'s
     * construction. In EDIT mode, reuses an existing "No" obs UUID so the save
     * loop updates it instead of inserting a duplicate.
     */
    private ObsDTO createNoResponseObs(ParamInfo info) {
        ObsDTO obs = new ObsDTO();
        obs.setEncounteruuid(mEncounterUUID);
        obs.setConceptuuid(info.getConceptUUID());
        obs.setValue("No");
        obs.setCreatorUuid(new SessionManager(this).getCreatorID());
        obs.setCreatedDate(DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT));

        if (accessMode == PartogramConstants.AccessMode.EDIT) {
            // null -> insert, non-null -> update (same pattern as the save loop expects)
            obs.setUuid(findExistingNoObsUuid(info.getConceptUUID()));
        }
        return obs;
    }

    /** Finds a previously saved explicit "No" obs for this concept in the current encounter. */
    private String findExistingNoObsUuid(String conceptUuid) {
        List<ObsDTO> existing = new ObsDAO().getOBSByEncounterUUID(mEncounterUUID);
        for (ObsDTO old : existing) {
            if (conceptUuid.equals(old.getConceptuuid())
                    && old.getValue() != null
                    && old.getValue().trim().equalsIgnoreCase("no")) {
                return old.getUuid();
            }
        }
        return null;
    }

    /** Finds previously saved values (anything except an explicit "No") for this concept in the current encounter. */
    private List<String> findExistingValueObsUuids(String conceptUuid) {
        List<String> uuids = new ArrayList<>();
        for (ObsDTO old : new ObsDAO().getOBSByEncounterUUID(mEncounterUUID)) {
            if (conceptUuid.equals(old.getConceptuuid())
                    && (old.getValue() == null || !old.getValue().trim().equalsIgnoreCase("no"))) {
                uuids.add(old.getUuid());
            }
        }
        return uuids;
    }

    /**
     * Cards saved before the Yes -> No cleanup can hold both values and a "No" for Oxytocin/IV fluid.
     * Rows are loaded newest first, so once an answer is loaded an older opposite answer is stale.
     */
    private boolean isSupersededByNewerAnswer(ParamInfo info, String value) {
        if (TextUtils.isEmpty(info.getCapturedValue())) return false;
        boolean isNo = TextUtils.isEmpty(value) || value.equalsIgnoreCase("no");
        boolean isNoLoaded = info.getCheckedRadioOption() == ParamInfo.RadioOptions.NO;
        return isNo != isNoLoaded;
    }

    private ObsDTO buildObservation(ParamInfo info) {
        ObsDTO obsDTOData = new ObsDTO();
//        obsDTOData.setCreatorUuid(new SessionManager(this).getCreatorID());
        obsDTOData.setEncounteruuid(mEncounterUUID);
        obsDTOData.setConceptuuid(info.getConceptUUID());
        obsDTOData.setValue(info.getCapturedValue());
        if (mStageNumber == 1 || mStageNumber == 2) {
            obsDTOData.setComment(PartogramAlertEngine.getAlertNameUpdated(info));
        } else if (mStageNumber == 3) {
            obsDTOData.setComment(PartogramAlertEngine.getStage3AlertName(info));
        }
        //obsDTOData.setComment(PartogramAlertEngine.getAlertNameUpdated(info));
        obsDTOData.setCreatorUuid(new SessionManager(this).getCreatorID());
        obsDTOData.setCreatedDate(info.getCreatedDate());
        return obsDTOData;
    }

    private List<ObsDTO> mObsDTOList = new ArrayList<>();

    private void setEditData() {
        if (accessMode != PartogramConstants.AccessMode.WRITE) {
            mObsDTOList = new ObsDAO().getOBSByEncounterUUID(mEncounterUUID);
            for (int i = 0; i < mObsDTOList.size(); i++) {

                ObsDTO obsDTO = mObsDTOList.get(i);
                for (int j = 0; j < mItemList.size(); j++) {
                    for (int k = 0; k < mItemList.get(j).getParamInfoList().size(); k++) {
                        ParamInfo info = mItemList.get(j).getParamInfoList().get(k);
                        if (obsDTO.getConceptuuid().equals(info.getConceptUUID())) {
                            if (obsDTO.getConceptuuid().equals(UuidDictionary.MEDICINE)) {
                                Log.d(TAG, "setEditData: obsDTO.getValue() :: " + obsDTO.getValue());
                                if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                    //info.setCapturedValue(obsDTO.getValue());
                                    info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                    info.convertToMedicine(obsDTO);
                                } else {
                                    info.setCapturedValue(ParamInfo.RadioOptions.NO.name());
                                    info.setCheckedRadioOption(ParamInfo.RadioOptions.NO);
                                }
                            } else if (obsDTO.getConceptuuid().equals(UuidDictionary.IV_FLUIDS)) {
                                // "No" is now a saved value — treat it as the No state, not medication JSON (mirrors Medicine readback)
                                if (isSupersededByNewerAnswer(info, obsDTO.getValue())) {
                                    Log.d(TAG, "setEditData: skipping older conflicting answer for " + info.getParamName());
                                } else if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                    info.setCapturedValue(obsDTO.getValue());
                                    info.getMedication(obsDTO, obsDTO.getValue(), obsDTO.getCreatedDate(true), obsDTO.getConceptuuid());
                                } else {
                                    info.setCapturedValue(ParamInfo.RadioOptions.NO.name());
                                    info.setCheckedRadioOption(ParamInfo.RadioOptions.NO);
                                }
                             /*   if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                    info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                    info.getMedication(obsDTO);
                                }*/
                            } else if (obsDTO.getConceptuuid().equals(UuidDictionary.OXYTOCIN_UL_DROPS_MIN)) {
                                //info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                // "No" is now a saved value — treat it as the No state, not medication JSON (mirrors Medicine readback)
                                if (isSupersededByNewerAnswer(info, obsDTO.getValue())) {
                                    Log.d(TAG, "setEditData: skipping older conflicting answer for " + info.getParamName());
                                } else if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                    info.setCapturedValue(obsDTO.getValue());
                                    info.getMedication(obsDTO, obsDTO.getValue(), obsDTO.getCreatedDate(true), obsDTO.getConceptuuid());
                                } else {
                                    info.setCapturedValue(ParamInfo.RadioOptions.NO.name());
                                    info.setCheckedRadioOption(ParamInfo.RadioOptions.NO);
                                }

                              /*  if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                    info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                    info.getMedication(obsDTO);
                                }*/
                            } else if (obsDTO.getConceptuuid().equals(UuidDictionary.PLAN)) {
                                //if (obsDTO.getValue() != null && !obsDTO.getValue().isEmpty() && !obsDTO.getValue().equalsIgnoreCase("no")) {
                                info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                info.collectAllPlansInList(obsDTO);
                                // }
                            } else if (obsDTO.getConceptuuid().equals(UuidDictionary.ASSESSMENT)) {
                                if(mStageNumber == PartogramConstants.STAGE_3){
                                    info.setCapturedValue(obsDTO.getValue());
                                }else{
                                    info.setCapturedValue(ParamInfo.RadioOptions.YES.name());
                                    info.collectAllAssessmentsInList(obsDTO);
                                }
                            } else if (UuidDictionary.ONGOING_COMPLICATIONS_MOTHER.equals(obsDTO.getConceptuuid())
                                    || UuidDictionary.ONGOING_COMPLICATIONS_NEWBORN.equals(obsDTO.getConceptuuid())) {
                                String storedValue = obsDTO.getValue();
                                Log.d(TAG, "setEditData: storedValue kz : " + storedValue);

                                if (!TextUtils.isEmpty(storedValue)) {
                                    info.setCapturedValue(storedValue);
                                }
                            } else if (ValidateStage3Fields.INSTANCE.isRadioSelectField(obsDTO.getConceptuuid())) {
                                //info.setCreatedDate(obsDTO.getCreatedDate());
                                info.setCapturedValue(obsDTO.getValue());
                                if (radioHandler.isGenericConcept(info.getConceptUUID())) {
                                    if ("Y".equalsIgnoreCase(obsDTO.getValue()) || "YES".equalsIgnoreCase(obsDTO.getValue())) {
                                        info.setCheckedRadioOption(ParamInfo.RadioOptions.YES);
                                        info.setCapturedValue("YES");
                                    } else if ("N".equalsIgnoreCase(obsDTO.getValue()) || "NO".equalsIgnoreCase(obsDTO.getValue())) {
                                        info.setCheckedRadioOption(ParamInfo.RadioOptions.NO);
                                        info.setCapturedValue("NO");
                                    } else {
                                        info.setCheckedRadioOption(null);
                                    }
                                }
                            } else {
                                info.setCapturedValue(obsDTO.getValue());
                            }
                            break;
                        }
                    }

                }
            }
            Log.v("partogram", new Gson().toJson(mItemList));
        }
    }

    private void showErrorDialog(@StringRes int errorRes) {
        ConfirmationDialogFragment dialog = new ConfirmationDialogFragment.Builder(this)
                .content(getString(errorRes))
                .hideNegativeButton(true)
                .positiveButtonLabel(R.string.okay).build();
        dialog.show(getSupportFragmentManager(), dialog.getClass().getCanonicalName());
    }

    private void prepareDataForHourly() {
        Log.d(TAG, "checkhour prepareDataForHourly: ");
        mItemList.clear();
        for (int i = 0; i < PartogramConstants.SECTION_LIST.length; i++) {
            String section = PartogramConstants.SECTION_LIST[i];
            List<ParamInfo> paramInfoList = new ArrayList<>();
            for (int j = 0; j < PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).size(); j++) {
                boolean isFiveHourField = checkFiveHourField(encounterName);

                if (!encounterType.isEmpty() && encounterType.equalsIgnoreCase("normal")) {

                    if (PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isOnlyOneHourField()
                            || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isHalfHourField()
                            || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFifteenMinField()
                            || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isEachEncounterField()
                            || isFiveHourField && PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFiveHourField()) {
                        paramInfoList.add(PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j));
                    }
                } else if (PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isOnlyOneHourField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isHalfHourField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFifteenMinField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isEachEncounterField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFiveHourField()) {
                    paramInfoList.add(PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j));
                }

            }
            if (!paramInfoList.isEmpty()) {
                PartogramItemData partogramItemData = new PartogramItemData();
                partogramItemData.setParamSectionName(section);
                partogramItemData.setParamInfoList(paramInfoList);
                mItemList.add(partogramItemData);
            }
        }

        setEditData();

        PartogramQueryListingAdapter partogramQueryListingAdapter = new PartogramQueryListingAdapter(mRecyclerView, mVisitUUID,
                this, mItemList, partogramItemData -> {

        });
        partogramQueryListingAdapter.setAccessMode(accessMode);
        mRecyclerView.setAdapter(partogramQueryListingAdapter);
    }

    private void prepareDataForHalfHourly() {
        Log.d(TAG, "checkhour prepareDataForHalfHourly: ");

        mItemList.clear();
        for (int i = 0; i < PartogramConstants.SECTION_LIST.length; i++) {
            String section = PartogramConstants.SECTION_LIST[i];
            List<ParamInfo> paramInfoList = new ArrayList<>();
            for (int j = 0; j < PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).size(); j++) {
                ParamInfo paramInfo = PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j);
                paramInfo.setCurrentStage(mStageNumber);

                if (mStageNumber == STAGE_1
                        && !PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFiveHourField()
                        && (PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isHalfHourField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isEachEncounterField())) {
                    paramInfoList.add(paramInfo);

                } else if (mStageNumber == PartogramConstants.STAGE_2
                        && (paramInfo.isHalfHourField()
                        || paramInfo.isFifteenMinField()
                        || paramInfo.isEachEncounterField())) {
                    // Stage 2 _3 card: 30 min + 15 min + every-encounter fields
                    paramInfoList.add(paramInfo);
                }
            }
            if (!paramInfoList.isEmpty()) {
                PartogramItemData partogramItemData = new PartogramItemData();
                partogramItemData.setParamSectionName(section);
                partogramItemData.setParamInfoList(paramInfoList);
                mItemList.add(partogramItemData);
            }

        }

        setEditData();
        PartogramQueryListingAdapter partogramQueryListingAdapter = new PartogramQueryListingAdapter(mRecyclerView, mVisitUUID, this, mItemList, new PartogramQueryListingAdapter.OnItemSelection() {
            @Override
            public void onSelect(PartogramItemData partogramItemData) {

            }
        });
        partogramQueryListingAdapter.setAccessMode(accessMode);
        mRecyclerView.setAdapter(partogramQueryListingAdapter);
    }


    private void prepareDataForFifteenMins() {
        // TODO: Add logic here for 15mins section... @Lincoln
        Log.d(TAG, "checkhour prepareDataForFifteenMins: ");

        mItemList.clear();
        for (int i = 0; i < PartogramConstants.SECTION_LIST.length; i++) {
            String section = PartogramConstants.SECTION_LIST[i];
            List<ParamInfo> paramInfoList = new ArrayList<>();
            for (int j = 0; j < PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).size(); j++) {
                boolean isFiveHourField = checkFiveHourField(encounterName);
                if (PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFifteenMinField()
                        || PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isEachEncounterField()) {
                    paramInfoList.add(PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j));
                }
                if (!encounterType.isEmpty() && encounterType.equalsIgnoreCase("normal")) {
                    if (isFiveHourField && PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j).isFiveHourField()) {
                        paramInfoList.add(PartogramConstants.getSectionParamInfoMasterMap(mStageNumber).get(section).get(j));
                    }
                }
            }
            if (!paramInfoList.isEmpty()) {
                PartogramItemData partogramItemData = new PartogramItemData();
                partogramItemData.setParamSectionName(section);
                partogramItemData.setParamInfoList(paramInfoList);
                mItemList.add(partogramItemData);
            }
        }

        setEditData();

        PartogramQueryListingAdapter partogramQueryListingAdapter = new PartogramQueryListingAdapter(mRecyclerView, mVisitUUID, this, mItemList, partogramItemData -> {
        });
        partogramQueryListingAdapter.setAccessMode(accessMode);
        mRecyclerView.setAdapter(partogramQueryListingAdapter);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();

        if (id == android.R.id.home) {
            onBackPressed();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void showErrorDialogForValidations(String errorString) {
        ConfirmationDialogFragment dialog = new ConfirmationDialogFragment.Builder(this)
                .content(errorString)
                .hideNegativeButton(true)
                .positiveButtonLabel(R.string.okay).build();
        dialog.show(getSupportFragmentManager(), dialog.getClass().getCanonicalName());
    }


    private boolean checkFiveHourField(String encounterName) {
        List<String> listOfFiveHoursFields = new ArrayList<>();
        listOfFiveHoursFields.add("Stage1_Hour1_1");
        listOfFiveHoursFields.add("Stage1_Hour5_1");
        listOfFiveHoursFields.add("Stage1_Hour9_1");
        listOfFiveHoursFields.add("Stage1_Hour13_1");

        return listOfFiveHoursFields.contains(encounterName);
    }


/*
    private void compareLists(){
        boolean areItemsInList2 = true;

// Iterate through the elements of list1
        for ( item1 : list1) {
            boolean foundEqual = false;

            // Iterate through the elements of list2 to find a matching element
            for (YourModelClass item2 : list2) {
                // Compare the attributes or fields of YourModelClass
                if (item1.equals(item2)) {
                    foundEqual = true;
                    break;
                }
            }

            // If no matching element is found in list2, set the flag to false
            if (!foundEqual) {
                areItemsInList2 = false;
                break;
            }
        }

        if (areItemsInList2) {
            // All items in list1 are present in list2
            // Your code here
        } else {
            // Not all items in list1 are present in list2
            // Your code here
        }
    }
*/

    private ObsDTO buildOxytocinIvFluidData(String uuid, ParamInfo info) {
        Log.d(TAG, "buildOxytocinIvFluidData: info : " + new Gson().toJson(info));
        ObsDTO obs = new ObsDTO();
        obs.setUuid(uuid);
        obs.setConceptuuid(info.getConceptUUID());
        //obs.setValue(info.getMedication().toJson());
        obs.setValue(info.getCapturedValue());
        obs.setCreator(new SessionManager(this).getCreatorID());
        obs.setEncounteruuid(mEncounterUUID);
        //obs.setCreatedDate(info.getCreatedDate());
        obs.setCreatorUuid(new SessionManager(this).getCreatorID());
        return obs;
    }

    private void showToast(boolean isSynced) {
        if (isSynced) {
            Toast.makeText(this, "Data uploaded successfully!", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Unable to upload the data!", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean checkNewbornStatusIsLive() {

        try {

            EncounterDAO encounterDAO = new EncounterDAO();
            ObsDAO observationDAO = new ObsDAO();

            // 1️⃣ Get latest Stage 3 encounter for this visit
            EncounterDTO stage3Encounter = encounterDAO.getEncounterUuidByVisitUuidAndType(mVisitUUID, UuidDictionary.DELIVERY_OUTCOME_STAGE3);

            if (stage3Encounter == null) {
                Log.d(TAG, "Stage3 encounter not found");
                return false;
            }

            // 2️⃣ Get Birth Outcome observation
            List<ObsDTO> obsList = observationDAO.getObsRecordByEncounterUuid(stage3Encounter.getUuid());

            if (obsList == null || obsList.isEmpty()) {
                Log.d(TAG, "No observations found in Stage3 encounter");
                return false;
            }

            for (ObsDTO obs : obsList) {

                if (DeliveryDetailsConcept.BIRTH_TYPE.getUuid().equals(obs.getConceptuuid())) {
                    String value = obs.getValue();
                    Log.d(TAG, "Birth Outcome value: " + value);
                    if (value != null && value.equalsIgnoreCase("LIVE BIRTH")) {
                        return true;
                    }
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "checkNewbornStatusIsLive error", e);
        }

        return false;
    }

    private void prepareDataForStage3() {
        TreeMap<String, List<ParamInfo>> stage3Map = PartogramConstants.getSectionParamInfoMasterMap(STAGE_3);
        mItemList.clear();
        isLiveBirth = checkNewbornStatusIsLive();

      /*  boolean isFifteenMin = false;
        boolean isHalfHour = false;
        boolean isHourly = false;

        if (encounterName != null) {

            String name = encounterName.toLowerCase();

            if (name.contains("hour1")) {
                isFifteenMin = true;
            } else if (name.contains("hour2")) {
                isHalfHour = true;
            } else if (name.contains("hour3") || name.contains("hour4")) {
                isHourly = true;
            }
        }*/

        for (Map.Entry<String, List<ParamInfo>> entry : stage3Map.entrySet()) {
            String section = entry.getKey();
            //  Hide Newborn section ONLY if baby is not live
            if (section.equalsIgnoreCase("Newborn Monitoring") && !isLiveBirth) {
                Log.d(TAG, "Skipping Newborn Monitoring because baby is not live");
                continue;
            }
            List<ParamInfo> masterList = entry.getValue();
            List<ParamInfo> paramInfoList = new ArrayList<>();

            for (ParamInfo original : masterList) {
                // Create copy to avoid modifying master map object
                ParamInfo paramInfo = new ParamInfo(original);
                paramInfo.setCurrentStage(mStageNumber);
                paramInfoList.add(paramInfo);

               /* if (isFifteenMin && paramInfo.isFifteenMinField()) ||
                                (isHalfHour && paramInfo.isHalfHourField()) ||
                                (isHourly && paramInfo.isOnlyOneHourField()) ||
                                paramInfo.isEachEncounterField()) {
                 paramInfoList.add(paramInfo);
                }*/
            }
            if (!paramInfoList.isEmpty()) {
                PartogramItemData partogramItemData = new PartogramItemData();
                partogramItemData.setParamSectionName(section);
                partogramItemData.setParamInfoList(paramInfoList);

                mItemList.add(partogramItemData);
            }
        }
        setEditData();

        PartogramQueryListingAdapter adapter = new PartogramQueryListingAdapter(mRecyclerView, mVisitUUID, this, mItemList,
                partogramItemData -> {
                });
        adapter.setAccessMode(accessMode);
        mRecyclerView.setAdapter(adapter);
    }

    public static void logLargeString(String tag, String message) {
        if (message == null) return;

        int maxLogSize = 2000; // safe chunk
        for (int i = 0; i <= message.length() / maxLogSize; i++) {
            int start = i * maxLogSize;
            int end = Math.min((i + 1) * maxLogSize, message.length());
            Log.d(tag, message.substring(start, end));
        }
    }

    private void addGeneralRadioValuesOrNormalObs(
            ParamInfo info,
            ObsDAO obsDAO,
            String encounterUUID,
            List<ObsDTO> obsDTOList
    ) {
        try {
            String value = info.getCapturedValue();
            /*if (value == null || value.isEmpty()) {
                return; // radio never empty in real case
            }*/
            String uuid = obsDAO.getObsuuid(encounterUUID, info.getConceptUUID());

            ObsDTO obs = new ObsDTO();
            obs.setUuid(uuid);
            obs.setEncounteruuid(encounterUUID);
            obs.setConceptuuid(info.getConceptUUID());
            obs.setCreatorUuid(new SessionManager(this).getCreatorID());
            obs.setCreatedDate(
                    DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT)
            );

            if (value.equalsIgnoreCase("Yes")) {
                obs.setValue("Y");
            } else if (value.equalsIgnoreCase("No")) {
                obs.setValue("N");
            } else {
                obs.setValue(value);
            }

            obsDTOList.add(obs);

        } catch (Exception e) {
            e.printStackTrace();
        }


    }

    @Override
    public void onNetworkAvailable(@NotNull NetworkStatus status) {
        super.onNetworkAvailable(status);
    }

    @Override
    public void onNetworkChanged(@NotNull NetworkStatus status) {
        super.onNetworkChanged(status);
    }

    @Override
    public void onNetworkLost() {
        super.onNetworkLost();
    }
    private void showEpartogramView() {
        Intent intent = NetworkConnection.isOnline(this)
                ? new Intent(this, EpartogramViewActivity.class)
                : new Intent(this, OfflineEPartogramViewActivity.class);

        intent.putExtra("patientuuid", mPatientUuid);
        intent.putExtra("visituuid", mVisitUUID);
        startActivity(intent);
    }

    private void showPostpartumReport() {
        Intent intent = NetworkConnection.isOnline(this)
                ? new Intent(this, ViewPostPartumReportActivity.class)
                : new Intent(this, OfflineStage3ViewActivity.class);

        intent.putExtra("patientName", mPatientName);
        intent.putExtra("patientuuid", mPatientUuid);
        intent.putExtra("visituuid", mVisitUUID);
        startActivity(intent);
    }
}