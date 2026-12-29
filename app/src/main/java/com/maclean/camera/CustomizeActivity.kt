package com.maclean.camera

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/**
 * Edits a copy of the profile. Nothing changes in the camera until the user
 * presses "Save and open camera".
 */
class CustomizeActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_TAB = "tab"
        private const val STATE_DRAFT = "draft"
        private const val STATE_TAB = "tab"
        private const val STATE_RESET = "reset"

        private const val PRIVACY_POLICY_URL =
            "https://macleancamera.blogspot.com/p/privacy-policy-maclean-camera.html"

        const val TAB_COMPANY = 0
        const val TAB_SITE = 2

        val PURPOSES = listOf(
            "Site inspection", "Work progress", "Before work",
            "After work", "Defect", "Delivery"
        )

        private val ROLES = listOf(
            "Site supervisor", "Engineer", "Technician",
            "Safety officer", "Driver"
        )

        private val COLORS = listOf(
            "Blue" to "#03528B", "Navy" to "#14213D", "Black" to "#1C2227",
            "Green" to "#1D6B45", "Teal" to "#0B6B73", "Red" to "#A3231C",
            "Purple" to "#56308C", "Brown" to "#7A4300", "Yellow" to "#F4C430"
        )

        /** Last camera picture and address, only used for the example on top. */
        private var examplePicture: Bitmap? = null
        private var exampleLocation = LocationInfo()

        fun open(
            context: Context,
            tab: Int,
            picture: Bitmap?,
            location: LocationInfo
        ) {
            examplePicture = picture
            exampleLocation = location
            context.startActivity(
                Intent(context, CustomizeActivity::class.java)
                    .putExtra(EXTRA_TAB, tab)
            )
        }
    }

    private lateinit var saved: WatermarkProfile
    private lateinit var draft: WatermarkProfile
    private lateinit var logo: Bitmap
    private var logoFile = ""
    private var tab = TAB_COMPANY
    private var resetPositions = false

    private lateinit var preview: WatermarkPreviewView
    private lateinit var tabs: List<TextView>
    private lateinit var pages: List<View>

    private val pickPicture =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) cropLogo.launch(uri)
        }

    private val cropLogo =
        registerForActivityResult(LogoCropActivity.Contract()) { file ->
            if (file != null) change { copy(logoFile = file, showLogo = true) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_customize)
        applyScreenInsets(
            findViewById(R.id.customizeRoot), darkIcons = true
        ) { keyboardVisible ->
            // While typing, leave the room to the example and the fields.
            val visibility = if (keyboardVisible) View.GONE else View.VISIBLE
            findViewById<View>(R.id.titleBar).visibility = visibility
            findViewById<View>(R.id.saveButton).visibility = visibility
        }

        saved = WatermarkStore.loadProfile(this)
        draft = savedInstanceState?.getString(STATE_DRAFT)
            ?.let { WatermarkProfile.fromJson(it) } ?: saved
        tab = savedInstanceState?.getInt(STATE_TAB)
            ?: intent.getIntExtra(EXTRA_TAB, TAB_COMPANY)
        resetPositions = savedInstanceState?.getBoolean(STATE_RESET) ?: false

        logoFile = draft.logoFile
        logo = LogoStore.load(this, logoFile)

        preview = findViewById(R.id.watermarkPreview)
        preview.setPicture(examplePicture)

        setupTabs()
        setupFields()
        setupStyle()

        findViewById<View>(R.id.chooseLogoButton)
            .setOnClickListener { pickPicture.launch("image/*") }
        findViewById<View>(R.id.defaultLogoButton)
            .setOnClickListener { change { copy(logoFile = "") } }
        findViewById<View>(R.id.privacyPolicyButton)
            .setOnClickListener { openPrivacyPolicy() }
        findViewById<View>(R.id.closeButton)
            .setOnClickListener { leave() }
        findViewById<View>(R.id.saveButton)
            .setOnClickListener { save() }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = leave()
            }
        )

        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DRAFT, draft.toJson())
        outState.putInt(STATE_TAB, tab)
        outState.putBoolean(STATE_RESET, resetPositions)
    }

    private fun change(edit: WatermarkProfile.() -> WatermarkProfile) {
        draft = draft.edit()
        refresh()
    }

    // ------------------------------------------------------------------- tabs

    private fun setupTabs() {
        tabs = listOf(
            findViewById(R.id.tabCompany),
            findViewById(R.id.tabPerson),
            findViewById(R.id.tabSite),
            findViewById(R.id.tabStyle)
        )
        pages = listOf(
            findViewById(R.id.pageCompany),
            findViewById(R.id.pagePerson),
            findViewById(R.id.pageSite),
            findViewById(R.id.pageStyle)
        )
        tabs.forEachIndexed { index, view ->
            view.setOnClickListener {
                tab = index
                showTab()
                findViewById<View>(R.id.pageScroll).scrollTo(0, 0)
            }
        }
        showTab()
    }

    private fun showTab() {
        tabs.forEachIndexed { index, view -> view.isSelected = index == tab }
        pages.forEachIndexed { index, view ->
            view.visibility = if (index == tab) View.VISIBLE else View.GONE
        }
    }

    // ------------------------------------------------------------ text fields

    private fun setupFields() {
        field(R.id.companyInput, draft.company) { copy(company = it) }
        field(R.id.personInput, draft.person) { copy(person = it) }
        field(R.id.roleInput, draft.role) { copy(role = it) }
        field(R.id.staffIdInput, draft.staffId) { copy(staffId = it) }
        field(R.id.siteInput, draft.site) { copy(site = it) }
        field(R.id.jobInput, draft.job) { copy(job = it) }
        field(R.id.purposeInput, draft.purpose) { copy(purpose = it) }
        field(R.id.noteInput, draft.note) { copy(note = it) }
    }

    private fun field(
        id: Int,
        value: String,
        edit: WatermarkProfile.(String) -> WatermarkProfile
    ) {
        val input = findViewById<EditText>(id)
        // The draft is restored by this screen, not by the text field.
        input.isSaveEnabled = false
        input.setText(value)
        input.afterChange { text -> change { edit(text.trim()) } }
    }

    private fun EditText.afterChange(action: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) = Unit

            override fun afterTextChanged(s: Editable?) = action(s.toString())
        })
    }

    private fun setField(id: Int, value: String) {
        findViewById<EditText>(id).apply {
            setText(value)
            setSelection(text.length)
        }
    }

    // ------------------------------------------------------------------ style

    private fun setupStyle() {
        toggle(R.id.logoPlateSwitch, draft.logoPlate) { copy(logoPlate = it) }
        toggle(R.id.showLogoSwitch, draft.showLogo) { copy(showLogo = it) }
        toggle(R.id.showRoleSwitch, draft.showRole) { copy(showRole = it) }
        toggle(R.id.showTimeSwitch, draft.showTime) { copy(showTime = it) }
        toggle(R.id.showAddressSwitch, draft.showAddress) {
            copy(showAddress = it)
        }
        toggle(R.id.showGpsSwitch, draft.showGps) { copy(showGps = it) }
        toggle(R.id.showNoteSwitch, draft.showNote) { copy(showNote = it) }
        toggle(R.id.keepOriginalSwitch, draft.keepOriginal) {
            copy(keepOriginal = it)
        }
        toggle(R.id.glassSwitch, draft.glassBackground) {
            copy(glassBackground = it)
        }

        val colorInput = findViewById<EditText>(R.id.colorInput)
        colorInput.isSaveEnabled = false
        colorInput.afterChange { text ->
            val code = text.trim().removePrefix("#")
            if (code.matches(Regex("[0-9a-fA-F]{6}"))) {
                val color = Color.parseColor("#$code")
                if (color != draft.accent) change { copy(accent = color) }
            }
        }

        findViewById<View>(R.id.resetPositionButton).setOnClickListener {
            resetPositions = true
            refresh()
            Toast.makeText(
                this, "Size and position will reset when you save.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun toggle(
        id: Int,
        value: Boolean,
        edit: WatermarkProfile.(Boolean) -> WatermarkProfile
    ) {
        findViewById<SwitchCompat>(id).apply {
            isSaveEnabled = false
            isChecked = value
            setOnCheckedChangeListener { _, checked -> change { edit(checked) } }
        }
    }

    // ---------------------------------------------------------------- refresh

    private fun refresh() {
        if (logoFile != draft.logoFile) {
            logoFile = draft.logoFile
            logo = LogoStore.load(this, logoFile)
        }

        preview.show(
            logo,
            WatermarkData(draft, exampleLocation, System.currentTimeMillis()),
            if (resetPositions) {
                WatermarkSettings.defaultFor(draft.template)
            } else {
                WatermarkStore.loadSettings(this, draft.template)
            }
        )

        findViewById<ImageView>(R.id.logoImage).setImageBitmap(logo)
        findViewById<View>(R.id.defaultLogoButton).visibility =
            if (draft.logoFile.isEmpty()) View.GONE else View.VISIBLE
        findViewById<SwitchCompat>(R.id.showLogoSwitch).isChecked =
            draft.showLogo
        findViewById<View>(R.id.glassSwitch).visibility =
            if (draft.template == WatermarkTemplate.CLASSIC) {
                View.VISIBLE
            } else {
                View.GONE
            }

        showChips(R.id.roleChips, ROLES, { it }, { it == draft.role }) {
            setField(R.id.roleInput, it)
        }
        showChips(R.id.purposeChips, PURPOSES, { it }, { it == draft.purpose }) {
            // A second tap clears it.
            setField(R.id.purposeInput, if (it == draft.purpose) "" else it)
        }
        showChips(
            R.id.templateChips,
            WatermarkTemplate.entries,
            { it.label },
            { it == draft.template }
        ) { change { copy(template = it) } }

        showSavedPeople()
        showSavedSites()
        showColors()
    }

    private fun showSavedPeople() {
        val people = WatermarkStore.loadPeople(this)
        findViewById<View>(R.id.peopleGroup).visibility =
            if (people.isEmpty()) View.GONE else View.VISIBLE

        showChips(
            R.id.peopleChips,
            people,
            { it.name },
            { it == SavedPerson(draft.person, draft.role, draft.staffId) },
            onRemove = {
                askToRemove(it.name) { WatermarkStore.removePerson(this, it) }
            }
        ) {
            setField(R.id.personInput, it.name)
            setField(R.id.roleInput, it.role)
            setField(R.id.staffIdInput, it.staffId)
        }
    }

    private fun showSavedSites() {
        val sites = WatermarkStore.loadSites(this)
        findViewById<View>(R.id.sitesGroup).visibility =
            if (sites.isEmpty()) View.GONE else View.VISIBLE

        showChips(
            R.id.siteChips,
            sites,
            { it.name },
            { it == SavedSite(draft.site, draft.job) },
            onRemove = {
                askToRemove(it.name) { WatermarkStore.removeSite(this, it) }
            }
        ) {
            setField(R.id.siteInput, it.name)
            setField(R.id.jobInput, it.job)
        }
    }

    private fun askToRemove(name: String, remove: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage("Remove $name from the saved list?")
            .setPositiveButton("Remove") { _, _ ->
                remove()
                refresh()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun <T> showChips(
        layoutId: Int,
        items: List<T>,
        label: (T) -> String,
        isSelected: (T) -> Boolean,
        onRemove: ((T) -> Unit)? = null,
        onPick: (T) -> Unit
    ) {
        val layout = findViewById<ChipFlowLayout>(layoutId)

        // Reuse the chips: this runs on every typed letter.
        if (layout.tag != items) {
            layout.tag = items
            layout.removeAllViews()
            items.forEach {
                layoutInflater.inflate(R.layout.view_chip, layout, true)
            }
        }

        items.forEachIndexed { index, item ->
            (layout.getChildAt(index) as TextView).apply {
                text = label(item)
                this.isSelected = isSelected(item)
                setOnClickListener { onPick(item) }
                if (onRemove != null) {
                    setOnLongClickListener {
                        onRemove(item)
                        true
                    }
                }
            }
        }
    }

    private fun showColors() {
        val row = findViewById<ChipFlowLayout>(R.id.colorChips)
        val density = resources.displayMetrics.density

        if (row.childCount == 0) {
            COLORS.forEach { (name, hex) ->
                val color = Color.parseColor(hex)
                row.addView(
                    View(this).apply {
                        contentDescription = name
                        tag = color
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            findViewById<EditText>(R.id.colorInput).setText("")
                            change { copy(accent = color) }
                        }
                    },
                    ViewGroup.LayoutParams(
                        (48 * density).toInt(), (48 * density).toInt()
                    )
                )
            }
        }

        for (index in 0 until row.childCount) {
            val view = row.getChildAt(index)
            val color = view.tag as Int
            val selected = color == draft.accent
            view.isSelected = selected
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setStroke(
                    (4 * density).toInt(),
                    if (selected) Color.rgb(242, 169, 0) else Color.WHITE
                )
            }
        }

        findViewById<View>(R.id.colorSample).backgroundTintList =
            ColorStateList.valueOf(draft.accent)
    }

    // ------------------------------------------------------------ leave / save

    private fun save() {
        WatermarkStore.saveProfile(this, draft)
        WatermarkStore.rememberPerson(
            this, SavedPerson(draft.person, draft.role, draft.staffId)
        )
        WatermarkStore.rememberSite(this, SavedSite(draft.site, draft.job))
        LogoStore.deleteAllExcept(this, draft.logoFile)

        if (resetPositions) {
            WatermarkTemplate.entries.forEach {
                WatermarkStore.saveSettings(
                    this, it, WatermarkSettings.defaultFor(it)
                )
            }
        }

        close()
    }

    private fun leave() {
        if (draft == saved && !resetPositions) {
            close()
            return
        }

        AlertDialog.Builder(this)
            .setMessage("Leave without saving your changes?")
            .setPositiveButton("Leave") { _, _ ->
                LogoStore.deleteAllExcept(this, saved.logoFile)
                close()
            }
            .setNegativeButton("Keep editing", null)
            .show()
    }

    private fun close() {
        examplePicture = null
        finish()
    }

    private fun openPrivacyPolicy() {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL))
            )
        } catch (_: Exception) {
            Toast.makeText(this, "No browser app found.", Toast.LENGTH_SHORT)
                .show()
        }
    }
}
