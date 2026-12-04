package com.dialplate.cgmbridge.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.NotificationLogEntry
import com.dialplate.cgmbridge.databinding.BottomSheetNotificationLogsBinding
import com.dialplate.cgmbridge.databinding.ItemNotificationLogBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Modal bottom sheet displaying live captured notifications, RemoteViews text, and log actions. */
class NotificationLogsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetNotificationLogsBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: BridgePrefs

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetNotificationLogsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = BridgePrefs(requireContext())
        binding.logsSheetRoot.applyEdgeToEdgeInsets(applyTop = false, applyBottom = false)
        binding.logsScrollView.applyEdgeToEdgeInsets(applyLeft = false, applyTop = false, applyRight = false)

        binding.btnShareLogs.setOnClickListener { shareLogs() }
        binding.btnClearLogs.setOnClickListener { confirmClearLogs() }

        renderLogs()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                GlucosePipeline.events.collect {
                    renderLogs()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        expandSheetOnStart()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun renderLogs() {
        val ctx = context ?: return
        val logs = prefs.getNotificationLogs()
        val hasLogs = logs.isNotEmpty()
        binding.btnShareLogs.isEnabled = hasLogs
        binding.btnClearLogs.isEnabled = hasLogs
        binding.layoutLogsEmpty.visibility = if (hasLogs) View.GONE else View.VISIBLE
        binding.layoutLogsList.visibility = if (hasLogs) View.VISIBLE else View.GONE

        val container = binding.layoutLogsList
        container.removeAllViews()
        if (!hasLogs) return

        val inflater = LayoutInflater.from(ctx)
        val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
        val fmt = SimpleDateFormat("HH:mm:ss", uiLocale)

        logs.forEachIndexed { index, item ->
            val rowBinding = ItemNotificationLogBinding.inflate(inflater, container, false)
            rowBinding.tvLogHeader.text = getString(
                R.string.log_entry_header_format,
                fmt.format(Date(item.capturedAtMs)),
                item.packageName,
                item.channelId ?: "-"
            )
            rowBinding.tvLogTitle.text = getString(
                R.string.log_entry_title_line,
                item.title.ifBlank { "-" }
            )
            rowBinding.tvLogBody.text = getString(
                R.string.log_entry_body_line,
                item.text.ifBlank { "-" }
            )
            rowBinding.tvLogOutcome.text = getString(
                R.string.log_entry_outcome_line,
                item.outcome
            )
            container.addView(rowBinding.root)
            if (index < logs.lastIndex) {
                container.addView(
                    MaterialDivider(ctx).apply {
                        dividerInsetStart = (20 * resources.displayMetrics.density).toInt()
                    }
                )
            }
        }
    }

    private fun shareLogs() {
        val logs = prefs.getNotificationLogs()
        if (logs.isEmpty()) {
            requireContext().showShortToast(getString(R.string.toast_no_logs_to_share))
            return
        }
        val payload = formatLogsForShare(logs)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_logs_title))
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_logs_title)))
    }

    private fun formatLogsForShare(logs: List<NotificationLogEntry>): String {
        val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
        val fmt = SimpleDateFormat("HH:mm:ss", uiLocale)
        return logs.joinToString("\n\n") { item ->
            getString(
                R.string.log_entry_format,
                fmt.format(Date(item.capturedAtMs)),
                item.packageName,
                item.channelId ?: "-",
                item.title,
                item.text,
                item.outcome
            )
        }
    }

    private fun confirmClearLogs() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_clear_logs_title)
            .setMessage(R.string.dialog_clear_logs_message)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.dialog_clear_logs_confirm) { _, _ ->
                prefs.clearNotificationLogs()
                GlucosePipeline.notifyUiChanged()
                renderLogs()
                requireContext().showShortToast(getString(R.string.toast_logs_cleared))
            }
            .show()
    }

    companion object {
        const val TAG = "NotificationLogsBottomSheet"
    }
}
