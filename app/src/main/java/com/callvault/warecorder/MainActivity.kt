package com.callvault.warecorder

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.callvault.warecorder.databinding.ActivityMainBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: RecordingsAdapter
    private var mediaPlayer: MediaPlayer? = null
    private var playingFilePath: String? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionStatus()
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshRecordingBanner()
            loadRecordings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        setupControls()
        setupAudioSourceSpinner()
        refreshPermissionStatus()
        refreshRecordingBanner()
        loadRecordings()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(CallRecorderService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stateReceiver, filter)
        }
        refreshPermissionStatus()
        refreshRecordingBanner()
        loadRecordings()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(stateReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    override fun onDestroy() {
        stopPlayback()
        super.onDestroy()
    }

    private fun setupRecyclerView() {
        adapter = RecordingsAdapter(
            onPlayToggle = { file -> togglePlayback(file) },
            onShare = { file -> shareRecording(file) },
            onDelete = { file -> deleteRecording(file) }
        )
        binding.rvRecordings.layoutManager = LinearLayoutManager(this)
        binding.rvRecordings.adapter = adapter
    }

    private fun setupControls() {
        binding.btnMicPermission.setOnClickListener {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(perms.toTypedArray())
        }

        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnNotificationAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        binding.btnManualRecord.setOnClickListener {
            if (!hasMicPermission()) {
                Toast.makeText(this, "Grant Microphone permission first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (CallRecorderService.isRecording) {
                CallSessionManager.stopRecordingService(this)
            } else {
                CallSessionManager.startRecordingService(
                    context = this,
                    direction = "Manual",
                    contactName = "Test_Clip",
                    manual = true
                )
            }
        }

        binding.switchRecordIncoming.isChecked = RecorderPrefs.isRecordIncoming(this)
        binding.switchRecordIncoming.setOnCheckedChangeListener { _, checked ->
            RecorderPrefs.setRecordIncoming(this, checked)
        }

        binding.switchRecordOutgoing.isChecked = RecorderPrefs.isRecordOutgoing(this)
        binding.switchRecordOutgoing.setOnCheckedChangeListener { _, checked ->
            RecorderPrefs.setRecordOutgoing(this, checked)
        }

        binding.switchWhatsAppBusiness.isChecked = RecorderPrefs.isIncludeWaBusiness(this)
        binding.switchWhatsAppBusiness.setOnCheckedChangeListener { _, checked ->
            RecorderPrefs.setIncludeWaBusiness(this, checked)
        }

        binding.switchAutoSpeaker.isChecked = RecorderPrefs.isAutoSpeakerphone(this)
        binding.switchAutoSpeaker.setOnCheckedChangeListener { _, checked ->
            RecorderPrefs.setAutoSpeakerphone(this, checked)
        }
    }

    private fun setupAudioSourceSpinner() {
        val modes = RecorderPrefs.AudioSourceMode.entries
        val spinnerAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            modes.map { it.label }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerAudioSource.adapter = spinnerAdapter
        binding.spinnerAudioSource.setSelection(RecorderPrefs.getAudioSourceMode(this).ordinal)

        binding.spinnerAudioSource.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                RecorderPrefs.setAudioSourceMode(this@MainActivity, modes[pos])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun refreshPermissionStatus() {
        val micOk = hasMicPermission()
        binding.tvMicStatus.text = if (micOk) "Granted" else "Permission required"
        binding.btnMicPermission.isEnabled = !micOk

        val accOk = isAccessibilityServiceEnabled()
        binding.tvAccessibilityStatus.text = if (accOk) "Active" else "Enable in Android Settings"

        val notifOk = isNotificationListenerEnabled()
        binding.tvNotificationStatus.text = if (notifOk) "Active" else "Enable in Android Settings"
    }

    private fun refreshRecordingBanner() {
        if (CallRecorderService.isRecording) {
            binding.tvRecordingStatus.text = "Recording active: ${CallRecorderService.activeRecordingLabel}"
            binding.btnManualRecord.text = "Stop Active Recording"
        } else {
            binding.tvRecordingStatus.text = "Standby — waiting for WhatsApp call"
            binding.btnManualRecord.text = "Start Manual Test Recording"
        }
    }

    private fun loadRecordings() {
        val dir = CallRecorderService.recordingsDirectory(this)
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("m4a", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

        val dateFmt = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
        val items = files.map { file ->
            val kb = (file.length() / 1024L).coerceAtLeast(1L)
            val dateStr = dateFmt.format(Date(file.lastModified()))
            RecordingItem(
                file = file,
                title = formatRecordingTitle(file.nameWithoutExtension),
                metadata = "$dateStr · ${kb} KB · M4A"
            )
        }

        binding.tvEmptyRecordings.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        adapter.submitList(items, playingFilePath)
    }

    private fun formatRecordingTitle(rawName: String): String {
        val withoutPrefix = rawName.removePrefix("WA_")
        val withoutTimestamp = withoutPrefix.replace(Regex("_\\d{8}_\\d{6}$"), "")
        val parts = withoutTimestamp.split('_', limit = 2)
        if (parts.size == 2) {
            val direction = parts[0].ifBlank { "Call" }
            val contact = parts[1].replace('_', ' ').trim().ifBlank { "WhatsApp Contact" }
            return "$direction · $contact"
        }
        return withoutTimestamp.replace('_', ' ').trim().ifBlank { rawName }
    }

    private fun togglePlayback(file: File) {
        if (playingFilePath == file.absolutePath) {
            stopPlayback()
            loadRecordings()
            return
        }

        stopPlayback()
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                    loadRecordings()
                }
                prepare()
                start()
            }
            playingFilePath = file.absolutePath
            loadRecordings()
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to play recording", Toast.LENGTH_SHORT).show()
            stopPlayback()
        }
    }

    private fun stopPlayback() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        playingFilePath = null
    }

    private fun shareRecording(file: File) {
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, "Share Call Recording"))
    }

    private fun deleteRecording(file: File) {
        if (playingFilePath == file.absolutePath) {
            stopPlayback()
        }
        if (file.delete()) {
            loadRecordings()
        }
    }

    private fun hasMicPermission(): Boolean {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        return mic && notif
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, WhatsAppCallAccessibilityService::class.java).flattenToString()
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(this, CallNotificationListener::class.java).flattenToString()
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabledListeners.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
