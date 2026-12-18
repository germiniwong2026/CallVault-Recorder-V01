package com.callvault.warecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CallRecorderService : Service() {

    companion object {
        const val ACTION_START = "com.callvault.warecorder.ACTION_START"
        const val ACTION_STOP = "com.callvault.warecorder.ACTION_STOP"
        const val ACTION_STATE_CHANGED = "com.callvault.warecorder.STATE_CHANGED"
        const val EXTRA_DIRECTION = "extra_direction"
        const val EXTRA_CONTACT = "extra_contact"
        const val EXTRA_MANUAL = "extra_manual"
        private const val CHANNEL_ID = "callvault_recording_channel"
        private const val NOTIFICATION_ID = 4102

        @Volatile
        var isRecording: Boolean = false
            private set

        @Volatile
        var isManualSession: Boolean = false
            private set

        @Volatile
        var activeRecordingLabel: String = ""
            private set

        fun recordingsDirectory(context: Context): File {
            val dir = File(context.getExternalFilesDir(null), "Recordings")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }
    }

    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var previousSpeakerState: Boolean? = null

    private val watchdogHandler = Handler(Looper.getMainLooper())
    private var sawVoipAudioMode = false
    private var normalAudioChecks = 0
    private var idleChecks = 0

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isRecording || isManualSession) return

            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val mode = audioManager.mode
            val inVoipAudio = mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE

            if (inVoipAudio) {
                sawVoipAudioMode = true
                normalAudioChecks = 0
                idleChecks = 0
            } else if (sawVoipAudioMode) {
                normalAudioChecks++
                if (normalAudioChecks >= 2 && !CallSessionManager.isNotificationCallActive) {
                    stopRecording()
                    stopSelf()
                    return
                }
            } else if (!CallSessionManager.isAccessibilityCallActive && !CallSessionManager.isNotificationCallActive) {
                idleChecks++
                if (idleChecks >= 2) {
                    stopRecording()
                    stopSelf()
                    return
                }
            } else {
                idleChecks = 0
            }

            watchdogHandler.postDelayed(this, 1500L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!isRecording) {
                    val direction = intent.getStringExtra(EXTRA_DIRECTION) ?: "Call"
                    val contact = intent.getStringExtra(EXTRA_CONTACT) ?: "WhatsApp"
                    isManualSession = intent.getBooleanExtra(EXTRA_MANUAL, false)
                    startRecording(direction, contact)
                }
            }
            ACTION_STOP -> {
                stopRecording()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecording(direction: String, contact: String) {
        createNotificationChannel()
        val label = "$direction · $contact"
        activeRecordingLabel = label

        val notification = buildNotification("Recording $label")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeContact = contact.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28).ifBlank { "Contact" }
        val fileName = "WA_${direction}_${safeContact}_$timestamp.m4a"
        outputFile = File(recordingsDirectory(this), fileName)

        if (RecorderPrefs.isAutoSpeakerphone(this) && !isManualSession) {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            previousSpeakerState = audioManager.isSpeakerphoneOn
            audioManager.isSpeakerphoneOn = true
        }

        val preferredSource = RecorderPrefs.getAudioSourceMode(this).androidSource
        val started = tryStartMediaRecorder(preferredSource, outputFile!!)
            || (preferredSource != MediaRecorder.AudioSource.VOICE_COMMUNICATION &&
                tryStartMediaRecorder(MediaRecorder.AudioSource.VOICE_COMMUNICATION, outputFile!!))
            || tryStartMediaRecorder(MediaRecorder.AudioSource.MIC, outputFile!!)

        if (started) {
            isRecording = true
            sawVoipAudioMode = false
            normalAudioChecks = 0
            idleChecks = 0
            if (!isManualSession) {
                watchdogHandler.removeCallbacks(watchdogRunnable)
                watchdogHandler.postDelayed(watchdogRunnable, 1500L)
            }
            notifyStateChanged()
        } else {
            outputFile?.delete()
            outputFile = null
            restoreSpeakerphone()
            if (!isManualSession) {
                CallSessionManager.resetSessionState()
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun tryStartMediaRecorder(audioSource: Int, file: File): Boolean {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        return try {
            recorder.apply {
                setAudioSource(audioSource)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            true
        } catch (_: Exception) {
            try {
                recorder.reset()
                recorder.release()
            } catch (_: Exception) {
            }
            false
        }
    }

    private fun stopRecording() {
        watchdogHandler.removeCallbacks(watchdogRunnable)
        val wasManual = isManualSession
        try {
            mediaRecorder?.apply {
                stop()
                reset()
                release()
            }
        } catch (_: Exception) {
            outputFile?.let {
                if (it.exists() && it.length() < 1024L) {
                    it.delete()
                }
            }
        } finally {
            mediaRecorder = null
            isRecording = false
            isManualSession = false
            activeRecordingLabel = ""
            sawVoipAudioMode = false
            normalAudioChecks = 0
            idleChecks = 0
            restoreSpeakerphone()
            if (!wasManual) {
                CallSessionManager.resetSessionState()
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            notifyStateChanged()
        }
    }

    private fun restoreSpeakerphone() {
        previousSpeakerState?.let { prev ->
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.isSpeakerphoneOn = prev
            previousSpeakerState = null
        }
    }

    private fun notifyStateChanged() {
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName))
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "WhatsApp Call Recording",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CallRecorderService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        watchdogHandler.removeCallbacks(watchdogRunnable)
        if (isRecording) {
            stopRecording()
        }
        super.onDestroy()
    }
}
