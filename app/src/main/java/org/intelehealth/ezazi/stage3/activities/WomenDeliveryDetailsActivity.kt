package org.intelehealth.ezazi.stage3.activities

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import org.intelehealth.ezazi.partogram.schedule.PartogramScheduler
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.textfield.TextInputLayout
import com.google.gson.Gson
import org.intelehealth.ezazi.R
import org.intelehealth.ezazi.activities.visitSummaryActivity.TimelineVisitSummaryActivity
import org.intelehealth.ezazi.app.AppConstants
import org.intelehealth.ezazi.database.dao.EncounterDAO
import org.intelehealth.ezazi.database.dao.ObsDAO
import org.intelehealth.ezazi.utilities.ObstetricValueReader
import org.intelehealth.ezazi.database.dao.VisitAttributeListDAO
import org.intelehealth.ezazi.database.dao.VisitsDAO
import org.intelehealth.ezazi.databinding.ActivityWomenDeliveryDetailsBinding
import org.intelehealth.ezazi.models.dto.EncounterDTO
import org.intelehealth.ezazi.models.dto.PatientAttributesDTO
import org.intelehealth.ezazi.stage3.Utils.DeliveryDetailsConcept
import org.intelehealth.ezazi.stage3.Utils.DeliveryDetailsUIController
import org.intelehealth.ezazi.stage3.Utils.NepaliDateUtils
import org.intelehealth.ezazi.stage3.db.DeliveryDetailsLocalDataSource
import org.intelehealth.ezazi.stage3.db.DeliveryDetailsObsMapper
import org.intelehealth.ezazi.stage3.db.DeliveryDetailsRepository
import org.intelehealth.ezazi.stage3.db.SaveDeliveryDetailsUseCase
import org.intelehealth.ezazi.stage3.factory.DeliveryDetailsViewModelFactory
import org.intelehealth.ezazi.stage3.models.DeliveryDetails
import org.intelehealth.ezazi.stage3.viewmodel.DeliveryDetailsViewModel
import org.intelehealth.ezazi.syncModule.SyncUtils
import org.intelehealth.ezazi.ui.dialog.ConfirmationDialogFragment
import org.intelehealth.ezazi.utilities.SessionManager
import org.intelehealth.ezazi.utilities.UuidDictionary
import org.intelehealth.klivekit.utils.DateTimeUtils
import java.util.Calendar
import java.util.Date
import java.util.UUID

private const val MAX_PLACENTA_INTERVAL_MIN = 60L
private const val WARN_PLACENTA_INTERVAL_MIN = 30L

class WomenDeliveryDetailsActivity : AppCompatActivity() {
    private val TAG = "WomenDeliveryDetailsAct"
    private lateinit var binding: ActivityWomenDeliveryDetailsBinding
    private lateinit var viewModel: DeliveryDetailsViewModel
    private lateinit var uiHandler: DeliveryDetailsUIController
    private var visitUuid: String? = null
    private var patientUuid: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWomenDeliveryDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setInsets()
        binding.bottomSheetAppBar.toolbar.setTitle(R.string.final_delivery_outcome_form)

        visitUuid = intent?.getStringExtra("visitUuid")
        patientUuid = intent?.getStringExtra("patientUuid")

        binding.bottomSheetAppBar.toolbar.setNavigationOnClickListener { v ->
            showBackConfirmationDialog()
        }


        val encounterDto = createEncounterDto()

        val repository = DeliveryDetailsRepository(
            DeliveryDetailsLocalDataSource(
                ObsDAO(),
                EncounterDAO(),
                VisitsDAO()
            ), DeliveryDetailsObsMapper(), SyncUtils()
        )
        val useCase = SaveDeliveryDetailsUseCase(repository)

        val factory = DeliveryDetailsViewModelFactory(useCase)

        viewModel = ViewModelProvider(this, factory)
            .get(DeliveryDetailsViewModel::class.java)
        binding.btnSave.setOnClickListener {
            val deliveryDetails = collectFormData()
            Log.d("kkcheck", "onCreate: deliveryDetails : " + Gson().toJson(deliveryDetails))
            if (validateFields(deliveryDetails)) {
                clearErrors()
                viewModel.saveDelivery(
                    encounterDto,
                    deliveryDetails,
                    SessionManager(this).creatorID,
                    "Stage3_Hour1_1",
                    VisitAttributeListDAO()
                )
            }
        }

        setupUIHandler()
        observeViewModel()

        onBackPressedDispatcher.addCallback(
            this, object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {
                    showBackConfirmationDialog()
                }
            }
        )
    }

    private fun setFieldError(layout: TextInputLayout, message: String) {
        layout.isFocusable = true
        layout.isFocusableInTouchMode = true
        layout.requestFocus()
        layout.error = message
    }

    private fun validateFields(deliveryDetails: DeliveryDetails): Boolean {
        // Clear previous errors first
        clearErrors()

        /* if (binding.etDateOfDelivery.text.isNullOrEmpty()) {
             setFieldError(binding.etlDateOfDelivery, getString(R.string.this_field_is_mandatory))
             return false
         }*/
        // Delivery Date Mandatory
        if (binding.etDateOfDelivery.text.isNullOrEmpty()) {
            setFieldError(
                binding.etlDateOfDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        // Delivery Time Mandatory
        if (binding.etTimeOfDelivery.text.isNullOrEmpty()) {
            setFieldError(
                binding.etlTimeOfDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        // Future Date-Time Check
        val deliveryDate = uiHandler.getDateOfDelivery()

        val deliveryDateTime = NepaliDateUtils.parseGregDateTime(
            deliveryDate,
            binding.etTimeOfDelivery.text.toString()
        )

        if (deliveryDate == null || deliveryDateTime == null) {
            setFieldError(binding.etlDateOfDelivery, getString(R.string.this_field_is_mandatory))
            return false
        }

        Log.d(TAG, "validateFields: deliveryDate : " + deliveryDate)
        Log.d(TAG, "validateFields: deliveryDateTime : " + deliveryDateTime)
        Log.d(TAG, "validateFields: date : " + Date())

        val nowToMinute = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

        if (!deliveryDateTime.before(nowToMinute)) {
            setFieldError(
                binding.etlDateOfDelivery,
                getString(R.string.date_of_delivery_future_not_allowed)
            )
            return false
        }

        // Past date time check
        val activeLaborDateTimeValue: String = ObstetricValueReader.value(
            patientUuid,
            visitUuid,
            PatientAttributesDTO.Columns.ACTIVE_LABOR_DIAGNOSED
        )

        val activeLaborParts = activeLaborDateTimeValue.trim().split(" ", limit = 2)
        val activeLaborDateTime = NepaliDateUtils.parseGregDateTime(
            activeLaborParts.getOrNull(0),
            activeLaborParts.getOrNull(1)
        )

        if (activeLaborDateTime != null && !deliveryDateTime.after(activeLaborDateTime)) {
            setFieldError(
                binding.etlDateOfDelivery,
                getString(R.string.date_of_delivery_cannot_be_before_the_active_labor_date)
            )
            return false
        }

        if (binding.etTimeOfDelivery.text.isNullOrEmpty()) {
            setFieldError(binding.etlTimeOfDelivery, getString(R.string.this_field_is_mandatory))
            return false
        }

        val selectedMode = binding.autotvModeOfDelivery.text?.toString()?.trim()
        val otherText = binding.etModeOfDeliveryOtherOption.text?.toString()?.trim()

        if (selectedMode.isNullOrEmpty()) {
            setFieldError(binding.etlModeOfDelivery, getString(R.string.this_field_is_mandatory))
            return false
        }
        if (selectedMode.equals(getString(R.string.other), ignoreCase = true)) {
            if (otherText.isNullOrEmpty()) {
                setFieldError(
                    binding.etlModeOfDeliveryOtherOption,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }
        }
        if (!validatePerinealTear()) return false

        if (deliveryDetails.placentaMembraneStatus.isNullOrEmpty()) {
            setFieldError(
                binding.etlPlacentaMembraneDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        if (binding.etDateOfPlacentaDelivery.text.isNullOrEmpty()) {
            setFieldError(
                binding.etlDateOfPlacentaDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        if (binding.etTimeOfPlacentaDelivery.text.isNullOrEmpty()) {
            setFieldError(
                binding.etlTimeOfPlacentaDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        val deliveryTime = binding.etTimeOfDelivery.text.toString().trim()
        val placentaTime = binding.etTimeOfPlacentaDelivery.text.toString().trim()

        val placentaDate = uiHandler.getDateOfPlacentaDelivery()
        val placentaDateTime = NepaliDateUtils.parseGregDateTime(placentaDate, placentaTime)

        if (placentaDate.isNullOrEmpty() || placentaDateTime == null) {
            setFieldError(
                binding.etlDateOfPlacentaDelivery,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }

        if (placentaDateTime.after(nowToMinute)) {
            setFieldError(
                binding.etlDateOfPlacentaDelivery,
                getString(R.string.placenta_delivery_future_not_allowed)
            )
            return false
        }

        val placentaInterval = placentaIntervalMinutes(
            deliveryDate, deliveryTime, placentaDate, placentaTime
        )

        if (placentaInterval == null || placentaInterval <= 0L) {
            setFieldError(
                binding.etlTimeOfPlacentaDelivery,
                getString(R.string.error_placenta_time_after_delivery)
            )
            return false
        }

        if (placentaInterval > MAX_PLACENTA_INTERVAL_MIN) {
            setFieldError(
                binding.etlTimeOfPlacentaDelivery,
                getString(R.string.error_placenta_within_sixty_minutes)
            )
            return false
        }

        if (!validatePlacentalAbnormality()) return false


        if (binding.actvAmtsl.text.isNullOrEmpty()) {
            setFieldError(binding.etlAmtsl, getString(R.string.this_field_is_mandatory))
            return false
        }
        if (binding.actvAmtsl.text.toString().contains(getString(R.string.other), true)
            && binding.etAmtslOtherOption.text.isNullOrEmpty()
        ) {
            setFieldError(binding.etlAmtslOtherOption, getString(R.string.this_field_is_mandatory))
            return false
        }

        if (deliveryDetails.typeOfBirth.isNullOrEmpty()) {
            setFieldError(binding.etlTypeOfBirth, getString(R.string.this_field_is_mandatory))
            return false
        }

        if (deliveryDetails.babyGender.isNullOrEmpty()) {
            setFieldError(binding.etlSex, getString(R.string.this_field_is_mandatory))
            return false
        }

        //  LIVE BIRTH VALIDATION
        if (deliveryDetails.typeOfBirth.equals("Live Birth", true)) {
            val apgar1 = binding.autotvApgar1.text.toString()
            val apgar5 = binding.autotvApgar5.text.toString()

            if (apgar1.isEmpty()) {
                setFieldError(binding.etlApgar1, getString(R.string.this_field_is_mandatory))
                return false
            }

            if (apgar5.isEmpty()) {
                setFieldError(binding.etlApgar5, getString(R.string.this_field_is_mandatory))
                return false
            }

            if (apgar1.toInt() !in 0..10) {
                setFieldError(binding.etlApgar1, getString(R.string.error_invalid_apgar_range))
                return false
            }
            if (apgar5.toInt() !in 0..10) {
                setFieldError(binding.etlApgar5, getString(R.string.error_invalid_apgar_range))
                return false
            }
            if (binding.autotvResuscitation.text.isNullOrEmpty()) {
                setFieldError(binding.etlResuscitation, getString(R.string.this_field_is_mandatory))
                return false
            }
            if (binding.etBirthWeightGrams.text.isNullOrEmpty()) {
                setFieldError(
                    binding.etlBirthWeightGrams,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }


            if (binding.autotvSkinToSkinContact.text.isNullOrEmpty()) {
                setFieldError(
                    binding.etlSkinToSkinContact,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }

            if (binding.autotvBreastfeedWithin1Hour.text.isNullOrEmpty()) {
                setFieldError(
                    binding.etlBreastfeedWithin1Hour,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }

            if (binding.autotvGestation.text.isNullOrEmpty()) {
                setFieldError(binding.etlGestation, getString(R.string.this_field_is_mandatory))
                return false
            }
        }
        if (!validateCongenital()) return false

        return true
    }

    private fun clearErrors() {
        binding.etlDateOfDelivery.error = null
        binding.etlTimeOfDelivery.error = null
        binding.etlModeOfDelivery.error = null
        binding.etlDegreeOfPerinealTear.error = null
        binding.etlPlacentaMembraneDelivery.error = null
        binding.etlDateOfPlacentaDelivery.error = null
        binding.etlTimeOfPlacentaDelivery.error = null
        binding.etlAmtsl.error = null
        binding.etlTypeOfBirth.error = null
        binding.etlSex.error = null
        binding.etlApgar1.error = null
        binding.etlApgar5.error = null
        binding.etlBirthWeightGrams.error = null
        binding.etlCongenitalYesOptions.error = null
        binding.tvPerinealTearValidationError.visibility = View.GONE
        binding.tvCordAbnormalityValidationError.visibility = View.GONE
    }

    private fun observeViewModel() {

        viewModel.saveResult.observe(this) { success ->
            if (success) {
                visitUuid?.let { PartogramScheduler.armFor(this@WomenDeliveryDetailsActivity, it) }
                Toast.makeText(this, getString(R.string.delivery_outcome_msg), Toast.LENGTH_SHORT)
                    .show()
                val syncUtils = SyncUtils()
                syncUtils.syncForeground("visitSummary")
                finish()
            } else {
                Toast.makeText(this, getString(R.string.failed_to_save_details), Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    private fun setupUIHandler() {
        uiHandler = DeliveryDetailsUIController(
            binding = binding,
            context = this,
            fragmentManager = supportFragmentManager,
            onPlacentaDateTimeChanged = { warnIfProlongedThirdStage() }
        )
        uiHandler.initialize()
    }

    private fun collectFormData(): DeliveryDetails {
        return DeliveryDetails().apply {
            //Section 1: Woman Delivery Details
            //dateOfDelivery = binding.etDateOfDelivery.text.toString().trim()
            dateOfDelivery = uiHandler.getDateOfDelivery()
            timeOfDelivery = binding.etTimeOfDelivery.text.toString().trim()
            modeOfDelivery = uiHandler.handleOtherField(
                mainValue = binding.autotvModeOfDelivery.text.toString(),
                otherValue = binding.etModeOfDeliveryOtherOption.text.toString()
                // triggerValues defaults to ["Other"]
            )
            perinealTear =
                uiHandler.getYesNoValue(binding.layoutPernealTearRadio.radioYesNoGroupCommon)
            degreeOfPerinealTear = binding.autotvDegreeOfPerinealTear.text.toString().trim()

            // Section 2: Placenta &amp; Membrane Delivery Details
            placentaMembraneStatus = binding.autotvPlacentaMembraneDelivery.text.toString().trim()
            dateOfPlacentaDelivery = uiHandler.getDateOfPlacentaDelivery()
            timeOfPlacentaDelivery = binding.etTimeOfPlacentaDelivery.text.toString().trim()
            placentalOrCordAbnormality = uiHandler.handleOtherField(
                mainValue = uiHandler.getYesNoValue(binding.layoutPlacentalAbnormalityRadio.radioYesNoGroupCommon),
                otherValue = binding.etPlacentalOrCordAbnormalityOtherOption.text.toString(),
                triggerValues = listOf("Yes")
            )

            amtsl = uiHandler.handleOtherField(
                mainValue = binding.actvAmtsl.text.toString(),
                otherValue = binding.etAmtslOtherOption.text.toString()
                // triggerValues defaults to ["Other"]
            )
//            amtsl= handleConditionalField(DeliveryDetailsConcept.MEDICATIONS_AMTSL.name, binding.actvAmtsl.text.toString(),  binding.actvAmtsl.text.toString(), binding.actvAmtsl.text.toString())

            // SECTION 3: Newborn Details

            //typeOfBirth = binding.actvTypeOfBirth.text.toString().trim()
            typeOfBirth = uiHandler.getTypeOfBirthValue()
            babyGender = binding.actvSex.text.toString().trim()
            apgarScore1Min = binding.autotvApgar1.text.toString().trim()
            apgarScore5Min = binding.autotvApgar5.text.toString().trim()
            resuscitation = binding.autotvResuscitation.text.toString().trim()
            birthWeightGrams = binding.etBirthWeightGrams.text.toString().trim()
            skinToSkinContact = binding.autotvSkinToSkinContact.text.toString().trim()
            breastfeedWithin1Hour = binding.autotvBreastfeedWithin1Hour.text.toString().trim()
            gestationWeeks = binding.autotvGestation.text.toString().trim()
            congenitalAnomalies = handleConditionalField(
                DeliveryDetailsConcept.CONGENITAL_ANOMALY.name,
                uiHandler.getYesNoValue(binding.layoutCongenitalAnomaliesRadio.radioYesNoGroupCommon),
                binding.autotvCongenitalYesOptions.text.toString(),
                binding.etCongenitalYesOtherOption.text.toString()
            )
            //typeOfStillBirth = binding.actvTypeOfStillBirth.text.toString().trim()
        }
    }

    private fun handleConditionalField(
        keyName: String,              // e.g. "complications"
        yesNoValue: String?,          // "Yes" / "No"
        selectedOptionsString: String?, // comma-separated values
        otherValue: String?,           // free text
    ): String {

        val cleanYesNo = yesNoValue?.trim()
        if (cleanYesNo.isNullOrEmpty()) return ""

        val jsonParts = mutableListOf<String>()

        // Add Yes/No
        jsonParts.add(""""$keyName": "$cleanYesNo"""")

        if (cleanYesNo.equals("Yes", ignoreCase = true)) {

            // Convert comma string to list
            val selectedOptions = selectedOptionsString
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }

            // Add list if exists
            if (!selectedOptions.isNullOrEmpty()) {
                val formattedList = selectedOptions.joinToString(", ") {
                    """"$it""""
                }
                jsonParts.add(""""$keyName": [$formattedList]""")
            }

            // Add other text if exists
            val cleanOther = otherValue?.trim()
            if (!cleanOther.isNullOrEmpty()) {
                jsonParts.add(""""other_text": "$cleanOther"""")
            }
        }

        return "{ ${jsonParts.joinToString(", ")} }"
    }

    private fun createEncounterDto(): EncounterDTO {
        return EncounterDTO().apply {
            uuid = UUID.randomUUID().toString()
            visituuid = visitUuid
            encounterTime = DateTimeUtils.getCurrentDateInUTC(AppConstants.UTC_FORMAT)
            provideruuid = SessionManager(this@WomenDeliveryDetailsActivity).providerID
            encounterTypeUuid = UuidDictionary.DELIVERY_OUTCOME_STAGE3
            syncd = false
            voided = 0
            privacynotice_value = "true"
        }
    }

    private fun validatePerinealTear(): Boolean {

        // 1️⃣ Yes/No selected?
        if (binding.layoutPernealTearRadio.radioYesNoGroupCommon.checkedRadioButtonId == -1) {
            binding.tvPerinealTearValidationError.visibility = View.VISIBLE
            binding.tvPerinealTearValidationError.text =
                getString(R.string.this_field_is_mandatory)
            return false
        }

        // Clear error if selected
        binding.tvPerinealTearValidationError.visibility = View.GONE

        // 2️⃣ If YES selected → Degree mandatory
        if (binding.layoutPernealTearRadio.radioYesCommon.isChecked) {

            if (binding.autotvDegreeOfPerinealTear.text.isNullOrEmpty()) {
                setFieldError(
                    binding.etlDegreeOfPerinealTear,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }

            binding.etlDegreeOfPerinealTear.error = null
        }

        // 3️⃣ If everything valid
        return true
    }

    private fun validatePlacentalAbnormality(): Boolean {
        val radioGroup = binding.layoutPlacentalAbnormalityRadio.radioYesNoGroupCommon
        val radioYes = binding.layoutPlacentalAbnormalityRadio.radioYesCommon

        // Optional — skip if nothing selected
        if (radioGroup.checkedRadioButtonId == -1) return true

        binding.tvCordAbnormalityValidationError.visibility = View.GONE

        // If YES → free text mandatory
        if (radioYes.isChecked &&
            binding.etPlacentalOrCordAbnormalityOtherOption.text.isNullOrEmpty()
        ) {
            setFieldError(
                binding.etlPlacentalOrCordAbnormalityOtherOption,
                getString(R.string.this_field_is_mandatory)
            )
            return false
        }
        return true
    }

    private fun validateCongenital(): Boolean {
        val radioGroup = binding.layoutCongenitalAnomaliesRadio.radioYesNoGroupCommon
        // yes/no
        if (radioGroup.checkedRadioButtonId == -1) {
            uiHandler.showCongenitalSelectionError()
            return false
        }

        // yes- dropdown
        if (binding.layoutCongenitalAnomaliesRadio.radioYesCommon.isChecked) {
            if (binding.autotvCongenitalYesOptions.text.isNullOrEmpty()) {
                setFieldError(
                    binding.etlCongenitalYesOptions,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }

            // dropdown - Other option - text mandatory
            if (binding.autotvCongenitalYesOptions.text.toString()
                    .equals(getString(R.string.other), true)
                && binding.etCongenitalYesOtherOption.text.isNullOrEmpty()
            ) {
                setFieldError(
                    binding.etlCongenitalYesOtherOption,
                    getString(R.string.this_field_is_mandatory)
                )
                return false
            }
        }
        return true
    }

    /**
     * Signed minutes from the delivery datetime to the placenta datetime. Negative or zero means
     * the placenta datetime does not strictly follow delivery. Null when either pair fails to
     * parse.
     *
     * Delegates to NepaliDateUtils.parseGregDateTime rather than deriving a formatter here: it
     * accepts 12-hour as well as 24-hour input and pins Locale.ENGLISH, both of which a local
     * "dd/MM/yyyy HH:mm" formatter would get wrong. The dates passed in are always the stored
     * Gregorian values, never the Bikram Sambat text shown on screen in Nepal.
     */
    private fun placentaIntervalMinutes(
        deliveryDate: String?,
        deliveryTime: String?,
        placentaDate: String?,
        placentaTime: String?
    ): Long? {
        val delivery = NepaliDateUtils.parseGregDateTime(deliveryDate, deliveryTime) ?: return null
        val placenta = NepaliDateUtils.parseGregDateTime(placentaDate, placentaTime) ?: return null
        return (placenta.time - delivery.time) / 60_000L
    }

    /**
     * Non-blocking caution when the third stage runs long, raised as soon as both placenta
     * fields are known rather than at save, matching how the partogram screen surfaces its
     * range warnings (PartogramQueryListingAdapter).
     *
     * Reads live field state rather than a DeliveryDetails, because it fires from the pickers,
     * before any model has been collected. placentaIntervalMinutes returns null while any of
     * the four values is still empty, so the toast simply waits for the missing one -- which
     * is what makes date-then-time and time-then-date behave identically.
     *
     * Deliberately NOT re-raised when the delivery date or time changes: the owner chose not to
     * make the screen that reactive.
     */
    private fun warnIfProlongedThirdStage() {
        val interval = placentaIntervalMinutes(
            uiHandler.getDateOfDelivery(),
            binding.etTimeOfDelivery.text?.toString()?.trim(),
            uiHandler.getDateOfPlacentaDelivery(),
            binding.etTimeOfPlacentaDelivery.text?.toString()?.trim()
        ) ?: return

        if (interval > WARN_PLACENTA_INTERVAL_MIN) {
            Toast.makeText(
                this, R.string.warn_prolonged_third_stage, Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun navigateToTimeline() {
        val patientName = intent?.getStringExtra("patientName")
        val providerID = intent?.getStringExtra("providerID")
        //val tag = intent?.getStringExtra("deliveryOutcome")

        val intent = Intent(this, TimelineVisitSummaryActivity::class.java).apply {
            putExtra("patientNameTimeline", patientName)
            putExtra("patientUuid", patientUuid)
            putExtra("visitUuid", visitUuid)
            putExtra("providerID", providerID)
            putExtra("tag", "timeline")

            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NEW_TASK
        }

        startActivity(intent)
        finish()
    }

    private fun showBackConfirmationDialog() {
        val dialog = ConfirmationDialogFragment.Builder(this)
            .content(getString(R.string.are_you_want_go_back))
            .positiveButtonLabel(R.string.yes)
            .build().apply {
                setListener {
                    navigateToTimeline()
                }
            }
        dialog.show(supportFragmentManager, dialog::class.java.canonicalName)
    }

    private fun setInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layoutParentDeliveryOutcome)) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                bars.left,
                bars.top,
                bars.right,
                maxOf(bars.bottom, ime.bottom)
            )
            insets
        }
    }
}