package com.yhchat.canary.ui.components.htmltext

import android.content.Context
import coil.request.ImageRequest

/** Implement on Application to apply host policies using the original rendering context. */
interface HtmlImageRequestFactory {
    fun createHtmlImageRequest(context: Context, url: String): ImageRequest
}
