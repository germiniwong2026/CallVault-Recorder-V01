package com.callvault.warecorder

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class WhatsAppCallAccessibilityService : AccessibilityService() {

    private val timerRegex = Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkgName = event?.packageName?.toString() ?: return
        val isWhatsApp = pkgName == "com.whatsapp" ||
            (pkgName == "com.whatsapp.w4b" && RecorderPrefs.isIncludeWaBusiness(this))

        if (!isWhatsApp) return

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        val viewIds = mutableListOf<String>()
        collectNodeData(root, texts, viewIds)
        if (texts.isEmpty() && viewIds.isEmpty()) return

        val joinedLower = texts.joinToString(" | ").lowercase()
        val idsLower = viewIds.joinToString(" | ").lowercase()
        val hasTimer = texts.any { timerRegex.matches(it.trim()) }

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val isVoipAudioMode = audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audioManager.mode == AudioManager.MODE_RINGTONE

        val hasCallViewIds = idsLower.contains("end_call") ||
            idsLower.contains("hangup") ||
            idsLower.contains("call_timer") ||
            idsLower.contains("voip_call") ||
            idsLower.contains("call_screen")

        val isIncomingScreen = joinedLower.contains("incoming voice call") ||
            joinedLower.contains("incoming video call") ||
            (joinedLower.contains("answer") && joinedLower.contains("decline"))

        val isOutgoingScreen = joinedLower.contains("calling") ||
            joinedLower.contains("ringing") ||
            joinedLower.contains("requesting") ||
            joinedLower.contains("connecting")

        val isActiveCallControls = hasCallViewIds ||
            ((joinedLower.contains("end-to-end encrypted") ||
                joinedLower.contains("whatsapp voice call") ||
                joinedLower.contains("whatsapp video call") ||
                joinedLower.contains("whatsapp audio call")) &&
                (hasTimer || isOutgoingScreen || isVoipAudioMode ||
                    joinedLower.contains("mute") || joinedLower.contains("speaker")))

        if (isIncomingScreen) {
            CallSessionManager.onCallSignal(
                context = this,
                source = "accessibility",
                active = true,
                direction = "Incoming",
                contactName = extractContactName(texts)
            )
        } else if (isActiveCallControls || isOutgoingScreen) {
            val direction = if (CallSessionManager.currentCallDirection == "Incoming" && hasTimer) {
                "Incoming"
            } else if (isOutgoingScreen) {
                "Outgoing"
            } else {
                CallSessionManager.currentCallDirection
            }
            CallSessionManager.onCallSignal(
                context = this,
                source = "accessibility",
                active = true,
                direction = direction,
                contactName = extractContactName(texts)
            )
        } else if (CallSessionManager.isAccessibilityCallActive) {
            CallSessionManager.onCallSignal(
                context = this,
                source = "accessibility",
                active = false
            )
        }
    }

    private fun collectNodeData(
        node: AccessibilityNodeInfo?,
        texts: MutableList<String>,
        viewIds: MutableList<String>
    ) {
        if (node == null) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
        node.viewIdResourceName?.trim()?.takeIf { it.isNotEmpty() }?.let { viewIds.add(it) }
        for (i in 0 until node.childCount) {
            collectNodeData(node.getChild(i), texts, viewIds)
        }
    }

    private fun extractContactName(texts: List<String>): String {
        val ignored = setOf(
            "end-to-end encrypted",
            "whatsapp voice call",
            "whatsapp video call",
            "whatsapp audio call",
            "incoming voice call",
            "incoming video call",
            "calling",
            "ringing",
            "connecting",
            "requesting",
            "mute",
            "speaker",
            "bluetooth",
            "answer",
            "decline",
            "hang up",
            "end call",
            "video",
            "add participant",
            "tap to return",
            "whatsapp"
        )
        return texts.firstOrNull { candidate ->
            val lower = candidate.lowercase()
            candidate.length in 2..40 &&
                !timerRegex.matches(candidate) &&
                ignored.none { lower.contains(it) }
        } ?: "WhatsApp_Contact"
    }

    override fun onInterrupt() {
        CallSessionManager.onCallSignal(this, source = "accessibility", active = false)
    }
}
