package com.omni.browser.ui

import com.omni.browser.BaseActivity
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.omni.browser.browser.CrxInstaller
import com.omni.browser.browser.ExtensionInfo
import com.omni.browser.browser.ExtensionsRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.databinding.ActivityExtensionsBinding
import com.omni.browser.databinding.ItemExtensionBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui
import java.util.concurrent.Executors

class ExtensionsActivity : BaseActivity() {

    private lateinit var binding: ActivityExtensionsBinding
    private lateinit var adapter: ExtensionsAdapter
    private val worker = Executors.newSingleThreadExecutor()

    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) install(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivityExtensionsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        ExtensionsRepository.load()
        adapter = ExtensionsAdapter(
            onToggle = { info, enabled -> toggle(info, enabled) },
            onDelete = { info -> confirmUninstall(info) }
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter

        binding.btnImport.setOnClickListener {
            pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
        }
        // 7.0: the store, like Vivaldi — browse it here, install without leaving.
        binding.btnStore.setOnClickListener { StoreActivity.start(this) }
        binding.btnInstallLink.setOnClickListener { promptStoreLink() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun reload() {
        adapter.submit(ExtensionsRepository.extensions.toList())
        val isEmpty = ExtensionsRepository.extensions.isEmpty()
        binding.empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.list.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun install(uri: Uri) {
        Ui.toast(this, "Importing extension…")
        worker.execute {
            // accepts .zip and .crx alike; the CRX header is stripped when present
            val result = CrxInstaller.installFile(this, uri)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { info ->
                    ChangeBus.extensionsChanged()
                    reload()
                    val extra = if (info.unsupported.isEmpty()) {
                        ""
                    } else {
                        "\nNot supported here: " + info.unsupported.joinToString(", ")
                    }
                    Ui.toast(this, "Installed ${info.name} ${info.version}$extra")
                }.onFailure { error ->
                    Ui.toast(this, "Import failed: ${error.message ?: "unknown error"}")
                }
            }
        }
    }

    /**
     * "Install from link": paste a Chrome Web Store URL (or a bare extension id)
     * and Omi downloads the official CRX and unpacks it.
     */
    private fun promptStoreLink() {
        Ui.input(
            this,
            "Install from the Chrome Web Store",
            "",
            "Store link or 32-letter extension id"
        ) { value ->
            val id = CrxInstaller.extensionId(value)
            if (id == null) {
                Ui.toast(this, "That is not a Chrome Web Store link or extension id")
                return@input
            }
            Ui.toast(this, "Downloading extension $id…")
            worker.execute {
                val result = CrxInstaller.installFromStore(this, id)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    result.onSuccess { info ->
                        ChangeBus.extensionsChanged()
                        reload()
                        val extra = if (info.unsupported.isEmpty()) "" else
                            "\nNot supported here: " + info.unsupported.joinToString(", ")
                        Ui.toast(this, "Installed ${info.name} ${info.version}$extra")
                    }.onFailure { error ->
                        Ui.toast(this, "Install failed: ${error.message ?: "unknown error"}")
                    }
                }
            }
        }
    }

    private fun toggle(info: ExtensionInfo, enabled: Boolean) {
        ExtensionsRepository.setEnabled(info.id, enabled)
        ChangeBus.extensionsChanged()
        Ui.toast(
            this,
            if (enabled) "${info.name} enabled — reload pages to run it"
            else "${info.name} disabled"
        )
    }

    private fun confirmUninstall(info: ExtensionInfo) {
        Ui.confirm(
            this,
            "Uninstall ${info.name}?",
            "The extension files and its local storage will be deleted.",
            "Uninstall"
        ) {
            ExtensionsRepository.uninstall(info.id)
            ChangeBus.extensionsChanged()
            reload()
        }
    }

    private class ExtensionsAdapter(
        private val onToggle: (ExtensionInfo, Boolean) -> Unit,
        private val onDelete: (ExtensionInfo) -> Unit
    ) : RecyclerView.Adapter<ExtensionsAdapter.Holder>() {

        private val items = ArrayList<ExtensionInfo>()

        fun submit(newItems: List<ExtensionInfo>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(private val binding: ItemExtensionBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(info: ExtensionInfo) {
                binding.extensionName.text = info.name
                val scriptCount = info.contentScripts.size
                binding.extensionMeta.text =
                    "v${info.version} · Manifest V${info.manifestVersion} · $scriptCount content script(s)"
                binding.extensionEnabled.setOnCheckedChangeListener(null)
                binding.extensionEnabled.isChecked = info.enabled
                binding.extensionEnabled.setOnCheckedChangeListener { _, checked -> onToggle(info, checked) }
                binding.btnDeleteExtension.setOnClickListener { onDelete(info) }
                if (info.unsupported.isEmpty()) {
                    binding.extensionWarning.visibility = View.GONE
                } else {
                    binding.extensionWarning.visibility = View.VISIBLE
                    binding.extensionWarning.text =
                        "Limited support — ${info.unsupported.joinToString(", ")}"
                }
            }
        }
    }
}
