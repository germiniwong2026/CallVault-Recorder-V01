package com.callvault.warecorder

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

object CallSessionManager {
    private val handler = Handler(Looper.getMainLooper())
    private var pendingStopRunnable: Runnable? = null

    @Volatile
    var isAccessibilityCallActive: Boolean = false
        private set

    @Volatile
    var isNotificationCallActive: Boolean = false
        private set

    @Volatile
    var currentCallDirection: String = "Unknown"
        private set

    @Volatile
    var currentContactName: String = "WhatsApp_Contact"
        private set

    @Synchronized
    fun onCallSignal(
        context: Context,
        source: String,
        active: Boolean,
        direction: String? = null,
        contactName: String? = null
    ) {
        if (source == "accessibility") {
            isAccessibilityCallActive = active
        } else if (source == "notification") {
            isNotificationCallActive = active
        }

        if (!direction.isNullOrBlank() && direction != "Unknown") {
            currentCallDirection = direction
        }
        if (!contactName.isNullOrBlank() && contactName != "WhatsApp_Contact") {
            currentContactName = contactName
        }

        val shouldBeActive = isAccessibilityCallActive || isNotificationCallActive
        if (shouldBeActive) {
            pendingStopRunnable?.let {
                handler.removeCallbacks(it)
                pendingStopRunnable = null
            }

            if (!CallRecorderService.isRecording) {
                val allowed = when (currentCallDirection) {
                    "Incoming" -> RecorderPrefs.isRecordIncoming(context)
                    "Outgoing" -> RecorderPrefs.isRecordOutgoing(context)
                    else -> RecorderPrefs.isRecordIncoming(context) || RecorderPrefs.isRecordOutgoing(context)
                }
                if (allowed) {
                    startRecordingService(context, currentCallDirection, currentContactName)
                }
            }
        } else if (CallRecorderService.isRecording && !CallRecorderService.isManualSession) {
            if (pendingStopRunnable == null) {
                val stopTask = Runnable {
                    if (!isAccessibilityCallActive && !isNotificationCallActive && !CallRecorderService.isManualSession) {
                        stopRecordingService(context)
                    }
                    pendingStopRunnable = null
                }
                pendingStopRunnable = stopTask
                handler.postDelayed(stopTask, 2000L)
            }
        }
    }

    @Synchronized
    fun resetSessionState() {
        pendingStopRunnable?.let {
            handler.removeCallbacks(it)
            pendingStopRunnable = null
        }
        isAccessibilityCallActive = false
        isNotificationCallActive = false
        currentCallDirection = "Unknown"
        currentContactName = "WhatsApp_Contact"
    }

    fun startRecordingService(
        context: Context,
        direction: String,
        contactName: String,
        manual: Boolean = false
    ) {
        val intent = Intent(context, CallRecorderService::class.java).apply {
            action = CallRecorderService.ACTION_START
            putExtra(CallRecorderService.EXTRA_DIRECTION, direction)
            putExtra(CallRecorderService.EXTRA_CONTACT, contactName)
            putExtra(CallRecorderService.EXTRA_MANUAL, manual)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopRecordingService(context: Context) {
        val intent = Intent(context, CallRecorderService::class.java).apply {
            action = CallRecorderService.ACTION_STOP
        }
        context.startService(intent)
    }
}
