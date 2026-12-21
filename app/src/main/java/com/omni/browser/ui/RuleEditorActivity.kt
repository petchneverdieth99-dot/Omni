package com.omni.browser.ui

import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import com.omni.browser.MainActivity
import com.omni.browser.browser.Blocker
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SiteRule
import com.omni.browser.databinding.ActivityRuleEditorBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui
import org.json.JSONObject

class RuleEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_PREFILL = "prefill"
        const val EXTRA_IS_NEW = "is_new"
    }

    private lateinit var binding: ActivityRuleEditorBinding
    private var ruleId: String = ""
    private var matchType: String = SiteRule.MATCH_CSS
    private var createdAt: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivityRuleEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        RulesRepository.load()
        val requestedId = intent.getStringExtra(EXTRA_RULE_ID)
        val existing = requestedId?.let { RulesRepository.find(it) }
        val prefill = intent.getStringExtra(EXTRA_PREFILL)?.let { raw ->
            try {
                SiteRule.fromJson(JSONObject(raw))
            } catch (t: Throwable) {
                null
            }
        }
        val base = existing?.copyRule() ?: prefill ?: SiteRule()
        ruleId = existing?.id ?: ""
        createdAt = base.createdAt

        setupMatchTypes()
        populate(base)
        wireButtons()

        supportActionBar?.title = if (existing == null) "New element rule" else "Edit element rule"
        binding.btnDelete.visibility =
            if (existing == null && prefill == null) android.view.View.GONE else android.view.View.VISIBLE
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun setupMatchTypes() {
        val labels = SiteRule.MATCH_TYPES.map { SiteRule.matchTypeLabel(it) }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        binding.matchInput.setAdapter(adapter)
        binding.matchInput.setOnItemClickListener { _, _, position, _ ->
            matchType = SiteRule.MATCH_TYPES[position]
            updateHints()
        }
    }

    private fun populate(rule: SiteRule) {
        matchType = rule.matchType
        binding.matchInput.setText(SiteRule.matchTypeLabel(matchType), false)
        binding.siteInput.setText(rule.site)
        binding.labelInput.setText(rule.label)
        binding.targetInput.setText(rule.targetId)
        binding.selectorInput.setText(rule.selector)
        binding.sourceInput.setText(rule.sourceUrl)
        binding.switchHide.isChecked = rule.hide
        binding.switchRemove.isChecked = rule.remove
        binding.textInput.setText(rule.text)
        binding.cssInput.setText(rule.cssText)
        binding.dxInput.setText(if (rule.dx != 0) rule.dx.toString() else "")
        binding.dyInput.setText(if (rule.dy != 0) rule.dy.toString() else "")
        binding.widthInput.setText(if (rule.width > 0) rule.width.toString() else "")
        binding.heightInput.setText(if (rule.height > 0) rule.height.toString() else "")
        binding.switchEnabled.isChecked = rule.enabled
        updateHints()
    }

    private fun updateHints() {
        when (matchType) {
            SiteRule.MATCH_CSS -> {
                binding.selectorField.helperText = "Required · e.g. #video-title or article[data-id=\"123\"]"
                binding.targetField.helperText = "Not used for CSS rules"
            }
            SiteRule.MATCH_YOUTUBE_VIDEO -> {
                binding.targetField.helperText = "Required · the 11 character video id"
                binding.selectorField.helperText = "Optional extra selector fallback"
            }
            SiteRule.MATCH_DANBOORU_POST -> {
                binding.targetField.helperText = "Required · the numeric post id"
                binding.selectorField.helperText = "Optional extra selector fallback"
            }
            SiteRule.MATCH_REDDIT_POST -> {
                binding.targetField.helperText = "Required · post id, without the t3_ prefix"
                binding.selectorField.helperText = "Optional extra selector fallback"
            }
            SiteRule.MATCH_WTRLAB_ITEM -> {
                binding.targetField.helperText = "Required · novel or chapter id"
                binding.selectorField.helperText = "Optional extra selector fallback"
            }
        }
    }

    private fun wireButtons() {
        binding.btnSave.setOnClickListener {
            if (saveRule() != null) {
                Ui.toast(this, "Rule saved")
                finish()
            }
        }
        binding.btnDelete.setOnClickListener { confirmDelete() }
        binding.btnPreview.setOnClickListener {
            val saved = saveRule(showToast = false) ?: return@setOnClickListener
            val intent = Intent(this, MainActivity::class.java)
            intent.putExtra(MainActivity.EXTRA_PREVIEW_RULE, saved.id)
            intent.data = android.net.Uri.parse(
                saved.sourceUrl.ifBlank { "https://${saved.site}" }
            )
            startActivity(intent)
            finish()
        }
    }

    private fun saveRule(showToast: Boolean = true): SiteRule? {
        val site = binding.siteInput.text?.toString()?.trim().orEmpty()
            .removePrefix("https://").removePrefix("http://").substringBefore('/').lowercase()
        if (site.isEmpty()) {
            Ui.toast(this, "Enter the website host this rule belongs to")
            return null
        }
        val selector = binding.selectorInput.text?.toString()?.trim().orEmpty()
        val target = binding.targetInput.text?.toString()?.trim().orEmpty()
        if (matchType == SiteRule.MATCH_CSS && selector.isEmpty()) {
            Ui.toast(this, "A CSS selector is required for selector rules")
            return null
        }
        if (matchType != SiteRule.MATCH_CSS && target.isEmpty()) {
            Ui.toast(this, "Enter the stable id for this match type")
            return null
        }
        if (selector.isNotEmpty() && !Blocker.isSafeSelector(selector)) {
            Ui.toast(this, "That selector contains characters that are not allowed")
            return null
        }
        val label = binding.labelInput.text?.toString()?.trim().orEmpty()
        val rule = SiteRule(
            id = ruleId,
            site = site,
            label = label.ifBlank { "Customize on $site" },
            matchType = matchType,
            targetId = target,
            selector = selector,
            sourceUrl = binding.sourceInput.text?.toString()?.trim().orEmpty(),
            enabled = binding.switchEnabled.isChecked,
            hide = binding.switchHide.isChecked,
            remove = binding.switchRemove.isChecked,
            text = binding.textInput.text?.toString().orEmpty(),
            cssText = binding.cssInput.text?.toString()?.trim().orEmpty(),
            dx = number(binding.dxInput.text?.toString(), -6000, 6000),
            dy = number(binding.dyInput.text?.toString(), -6000, 6000),
            width = number(binding.widthInput.text?.toString(), 0, 20000),
            height = number(binding.heightInput.text?.toString(), 0, 20000),
            createdAt = if (createdAt > 0) createdAt else System.currentTimeMillis()
        )
        if (!rule.hide && !rule.remove && !rule.hasAppearance()) {
            Ui.toast(this, "Choose at least one action: hide, remove, text, style, move or resize")
            return null
        }
        val saved = if (ruleId.isEmpty()) {
            RulesRepository.upsert(rule, mergeActions = false)
        } else {
            RulesRepository.update(rule)
            rule
        }
        ruleId = saved.id
        createdAt = saved.createdAt
        ChangeBus.rulesChanged()
        if (showToast) Ui.toast(this, "Rule saved")
        return saved
    }

    private fun number(raw: String?, min: Int, max: Int): Int {
        val value = raw?.trim()?.toIntOrNull() ?: return 0
        return value.coerceIn(min, max)
    }

    private fun confirmDelete() {
        if (ruleId.isEmpty()) {
            finish()
            return
        }
        Ui.confirm(this, "Delete this rule?", "It will be removed for this site only.", "Delete") {
            RulesRepository.delete(ruleId)
            ChangeBus.rulesChanged()
            finish()
        }
    }
}
