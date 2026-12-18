package com.callvault.warecorder

import java.io.File

data class RecordingItem(
    val file: File,
    val title: String,
    val metadata: String
)
