package com.omni.browser.ui

import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.omni.browser.R
import com.omni.browser.browser.Blocker
import com.omni.browser.browser.FilterList
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.SettingsRepository
import com.omni.browser.databinding.ActivityFiltersBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui

class FiltersActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFiltersBinding

    private val pickList = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importList(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        SettingsRepository.load()
        binding = ActivityFiltersBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        Blocker.load(this)
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun rebuild() {
        val content = binding.content
        content.removeAllViews()

        content.addView(note("Network rules stop ad and tracker requests before the page downloads them. Cosmetic rules hide leftover empty containers. Both run entirely on this device."))

        content.addView(switchRow(
            "Block ad & tracker requests",
            "Uses shouldInterceptRequest with every enabled list",
            SettingsRepository.adBlockEnabled
        ) { checked ->
            SettingsRepository.adBlockEnabled = checked
            SettingsRepository.save()
            Blocker.enabled = checked
            ChangeBus.filtersChanged()
        })

        content.addView(switchRow(
            "Hide leftover ad elements",
            "Injects cosmetic filters (#\u0023 selectors) into pages",
            SettingsRepository.cosmeticFilterEnabled
        ) { checked ->
            SettingsRepository.cosmeticFilterEnabled = checked
            SettingsRepository.save()
            Blocker.cosmeticEnabled = checked
            ChangeBus.filtersChanged()
        })

        content.addView(header("Filter lists"))
        Blocker.lists.forEach { list -> content.addView(listRow(list)) }

        content.addView(button("Import uBlock / Adblock filter list (.txt)") {
            pickList.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
        })

        content.addView(button("Block a domain manually") {
            Ui.input(this, "Block a domain", "", "ads.example.com") { domain ->
                if (Blocker.addManualDomain(this, domain)) {
                    ChangeBus.filtersChanged()
                    rebuild()
                    Ui.toast(this, "Domain blocked")
                } else {
                    Ui.toast(this, "That does not look like a domain")
                }
            }
        })

        val manual = Blocker.manualDomains()
        if (manual.isNotEmpty()) {
            content.addView(header("Manual blocks"))
            manual.forEach { domain ->
                content.addView(manualRow(domain))
            }
        }

        content.addView(note("uBlock Origin itself cannot run inside Android System WebView (it needs a background page and webRequest). Importing its filter lists gives you the same blocking behaviour for the parts that work at the network and CSS level. Extensions with content scripts can be imported from the Extensions screen."))
    }

    private fun listRow(list: FilterList): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 8f))

        val text = LinearLayout(this)
        text.orientation = LinearLayout.VERTICAL
        text.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val title = TextView(this)
        title.text = list.name
        title.textSize = 14f
        text.addView(title)

        val subtitle = TextView(this)
        subtitle.text = if (list.builtin) {
            "Built in · ${list.domains} domains · ${list.cosmetic} cosmetic rules"
        } else {
            "${list.domains} domains · ${list.cosmetic} cosmetic rules · ${Ui.whenText(list.importedAt)}"
        }
        subtitle.textSize = 11f
        text.addView(subtitle)
        row.addView(text)

        val switch = MaterialSwitch(this)
        switch.isChecked = list.enabled
        switch.setOnCheckedChangeListener { _, checked ->
            Blocker.setEnabled(this, list.id, checked)
            ChangeBus.filtersChanged()
            rebuild()
        }
        row.addView(switch)

        if (!list.builtin) {
            val delete = ImageButton(this)
            delete.setImageResource(R.drawable.ic_delete)
            delete.background = null
            delete.imageTintList = ColorStateList.valueOf(getColor(android.R.color.darker_gray))
            delete.setPadding(Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f))
            delete.setOnClickListener {
                Ui.confirm(this, "Delete list?", "“${list.name}” will be removed.", "Delete") {
                    Blocker.deleteList(this, list.id)
                    ChangeBus.filtersChanged()
                    rebuild()
                }
            }
            row.addView(delete)
        }
        return row
    }

    private fun manualRow(domain: String): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val text = TextView(this)
        text.text = domain
        text.textSize = 13f
        text.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(text)

        val remove = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        remove.text = "Remove"
        remove.setOnClickListener {
            Blocker.removeManualDomain(this, domain)
            ChangeBus.filtersChanged()
            rebuild()
        }
        row.addView(remove)
        return row
    }

    private fun header(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setTypeface(view.typeface, android.graphics.Typeface.BOLD)
        view.setPadding(0, Ui.dp(this, 18f), 0, Ui.dp(this, 4f))
        return view
    }

    private fun note(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 10f))
        return view
    }

    private fun switchRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 4f))

        val switch = MaterialSwitch(this)
        switch.text = title
        switch.textSize = 14f
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(switch)

        val sub = TextView(this)
        sub.text = subtitle
        sub.textSize = 11f
        sub.setPadding(Ui.dp(this, 4f), 0, 0, 0)
        row.addView(sub)
        return row
    }

    private fun button(text: String, onClick: () -> Unit): MaterialButton {
        val view = MaterialButton(this)
        view.text = text
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@FiltersActivity, 10f) }
        view.setOnClickListener { onClick() }
        return view
    }

    private fun importList(uri: Uri) {
        Ui.toast(this, "Reading filter list…")
        Thread {
            try {
                val name = queryName(uri)
                val text = contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: throw IllegalStateException("empty file")
                val report = Blocker.importList(this, name, text)
                runOnUiThread {
                    ChangeBus.filtersChanged()
                    rebuild()
                    Ui.toast(
                        this,
                        "Imported ${report.domains} domains and ${report.cosmetic} cosmetic rules"
                    )
                }
            } catch (t: Throwable) {
                runOnUiThread { Ui.toast(this, "Import failed: ${t.message ?: "unknown error"}") }
            }
        }.start()
    }

    private fun queryName(uri: Uri): String {
        var name = "Imported filter list"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) {
                    cursor.getString(index)?.let { name = it }
                }
            }
        } catch (t: Throwable) {
            // fall back to the default name
        }
        return name.removeSuffix(".txt").removeSuffix(".text")
    }
}
