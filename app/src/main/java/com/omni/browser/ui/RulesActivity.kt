package com.omni.browser.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.omni.browser.MainActivity
import com.omni.browser.R
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SiteRule
import com.omni.browser.databinding.ActivityRulesBinding
import com.omni.browser.databinding.ItemRuleBinding
import com.omni.browser.databinding.ItemSectionBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui

class RulesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRulesBinding
    private lateinit var adapter: RulesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivityRulesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        RulesRepository.load()
        adapter = RulesAdapter(
            onToggle = { rule, enabled -> toggleRule(rule, enabled) },
            onMore = { rule, anchor -> showRuleMenu(rule, anchor) },
            onRowClick = { rule -> editRule(rule) }
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter

        binding.btnAddRule.setOnClickListener { openEditor(null, null) }
        binding.btnPickFromPage.setOnClickListener { armPicker() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.rules, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_add_rule -> {
                openEditor(null, null)
                return true
            }
            R.id.action_pick_rule -> {
                armPicker()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun reload() {
        val rows = ArrayList<Row>()
        val grouped = RulesRepository.grouped()
        grouped.forEach { (site, rules) ->
            rows.add(Row.Header("$site  (${rules.size})"))
            rules.sortedByDescending { it.createdAt }.forEach { rows.add(Row.RuleRow(it)) }
        }
        adapter.submit(rows)
        val isEmpty = rows.isEmpty()
        binding.empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.list.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.note.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun armPicker() {
        val intent = Intent(this, MainActivity::class.java)
        intent.putExtra(MainActivity.EXTRA_ARM_PICK, true)
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(intent)
        Ui.toast(this, "Tap the crosshair, then tap the element in the page")
    }

    private fun openEditor(ruleId: String?, prefill: String?) {
        val intent = Intent(this, RuleEditorActivity::class.java)
        if (ruleId != null) intent.putExtra(RuleEditorActivity.EXTRA_RULE_ID, ruleId)
        if (prefill != null) intent.putExtra(RuleEditorActivity.EXTRA_PREFILL, prefill)
        if (ruleId == null) intent.putExtra(RuleEditorActivity.EXTRA_IS_NEW, true)
        startActivity(intent)
    }

    private fun toggleRule(rule: SiteRule, enabled: Boolean) {
        RulesRepository.setEnabled(rule.id, enabled)
        ChangeBus.rulesChanged()
        Ui.toast(
            this,
            if (enabled) "Rule enabled" else "Rule disabled — reload the page to see the original element"
        )
    }

    private fun showRuleMenu(rule: SiteRule, anchor: View) {
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        popup.menu.add("Edit rule").setOnMenuItemClickListener {
            editRule(rule)
            true
        }
        popup.menu.add("Preview on page").setOnMenuItemClickListener {
            previewRule(rule)
            true
        }
        popup.menu.add("Copy selector").setOnMenuItemClickListener {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("selector", rule.matchSummary()))
            Ui.toast(this, "Copied")
            true
        }
        popup.menu.add("Delete rule").setOnMenuItemClickListener {
            confirmDelete(rule)
            true
        }
        popup.show()
    }

    private fun editRule(rule: SiteRule) {
        openEditor(rule.id, null)
    }

    private fun previewRule(rule: SiteRule) {
        val url = rule.sourceUrl.ifBlank { "https://${rule.site}" }
        val intent = Intent(this, MainActivity::class.java)
        intent.putExtra(MainActivity.EXTRA_PREVIEW_RULE, rule.id)
        intent.data = android.net.Uri.parse(url)
        startActivity(intent)
    }

    private fun confirmDelete(rule: SiteRule) {
        Ui.confirm(
            this,
            "Delete this rule?",
            "${rule.label}\n\n${rule.site} · ${rule.matchSummary()}",
            "Delete"
        ) {
            RulesRepository.delete(rule.id)
            ChangeBus.rulesChanged()
            reload()
        }
    }

    // ------------------------------------------------------------------ rows

    private sealed class Row {
        data class Header(val title: String) : Row()
        data class RuleRow(val rule: SiteRule) : Row()
    }

    private class RulesAdapter(
        private val onToggle: (SiteRule, Boolean) -> Unit,
        private val onMore: (SiteRule, View) -> Unit,
        private val onRowClick: (SiteRule) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Row>()

        fun submit(newRows: List<Row>) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is Row.Header) TYPE_HEADER else TYPE_RULE

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderHolder(ItemSectionBinding.inflate(inflater, parent, false))
            } else {
                RuleHolder(ItemRuleBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> (holder as HeaderHolder).bind(row.title)
                is Row.RuleRow -> (holder as RuleHolder).bind(row.rule)
            }
        }

        private inner class HeaderHolder(private val binding: ItemSectionBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(title: String) {
                binding.sectionTitle.text = title
            }
        }

        private inner class RuleHolder(private val binding: ItemRuleBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(rule: SiteRule) {
                binding.ruleEnabled.setOnCheckedChangeListener(null)
                binding.ruleEnabled.isChecked = rule.enabled
                binding.ruleEnabled.setOnCheckedChangeListener { _, checked -> onToggle(rule, checked) }
                binding.ruleTitle.text = rule.label.ifBlank { rule.matchSummary() }
                binding.ruleSubtitle.text =
                    "${SiteRule.matchTypeLabel(rule.matchType)}\n${rule.matchSummary()} · ${rule.actionSummary()}"
                binding.ruleMore.setOnClickListener { onMore(rule, binding.ruleMore) }
                binding.root.setOnClickListener { onRowClick(rule) }
            }
        }

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_RULE = 1
        }
    }
}
