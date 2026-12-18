package com.callvault.warecorder

import android.content.Context
import android.media.MediaRecorder

object RecorderPrefs {
    private const val PREFS_NAME = "callvault_prefs"
    private const val KEY_INCOMING = "record_incoming"
    private const val KEY_OUTGOING = "record_outgoing"
    private const val KEY_WA_BUSINESS = "include_wa_business"
    private const val KEY_AUTO_SPEAKER = "auto_speakerphone"
    private const val KEY_AUDIO_SOURCE = "audio_source_mode"

    enum class AudioSourceMode(val label: String, val androidSource: Int) {
        VOICE_COMMUNICATION("VoIP Communication (Default)", MediaRecorder.AudioSource.VOICE_COMMUNICATION),
        VOICE_RECOGNITION("Voice Recognition (Low Processing)", MediaRecorder.AudioSource.VOICE_RECOGNITION),
        MIC("Raw Microphone (Best with Speakerphone)", MediaRecorder.AudioSource.MIC),
        VOICE_CALL("System Voice Call (Root / Privileged)", MediaRecorder.AudioSource.VOICE_CALL)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isRecordIncoming(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INCOMING, true)

    fun setRecordIncoming(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_INCOMING, enabled).apply()
    }

    fun isRecordOutgoing(context: Context): Boolean =
        prefs(context).getBoolean(KEY_OUTGOING, true)

    fun setRecordOutgoing(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OUTGOING, enabled).apply()
    }

    fun isIncludeWaBusiness(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WA_BUSINESS, true)

    fun setIncludeWaBusiness(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_WA_BUSINESS, enabled).apply()
    }

    fun isAutoSpeakerphone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SPEAKER, false)

    fun setAutoSpeakerphone(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SPEAKER, enabled).apply()
    }

    fun getAudioSourceMode(context: Context): AudioSourceMode {
        val name = prefs(context).getString(KEY_AUDIO_SOURCE, AudioSourceMode.VOICE_COMMUNICATION.name)
        return AudioSourceMode.entries.firstOrNull { it.name == name }
            ?: AudioSourceMode.VOICE_COMMUNICATION
    }

    fun setAudioSourceMode(context: Context, mode: AudioSourceMode) {
        prefs(context).edit().putString(KEY_AUDIO_SOURCE, mode.name).apply()
    }
}
