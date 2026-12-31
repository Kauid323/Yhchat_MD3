package com.yhchat.canary.data.model

import java.io.File

/** Valid only inside the preparation callback, which owns any temporary file. */
internal class UploadSource(
    val file: File,
    val key: String,
    val name: String,
    val mime: String,
    val width: Int = 0,
    val height: Int = 0
)
