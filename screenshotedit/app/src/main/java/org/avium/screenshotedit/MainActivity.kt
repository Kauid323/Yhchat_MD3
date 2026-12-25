/*
 * Copyright (C) 2026 The AviumUI Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.avium.screenshotedit

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.avium.screenshotedit.ui.screens.ScreenshotEditorScreen
import org.avium.screenshotedit.ui.theme.ScreenshotEditTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScreenshotEditTheme {
                ScreenshotEditorScreen(
                    initialUri = intent.data,
                    isEditIntent = intent.action == Intent.ACTION_EDIT,
                    preserveSource = intent.getBooleanExtra(EXTRA_PRESERVE_SOURCE, false),
                    onClose = { finish() },
                    onShare = { uri -> shareImage(uri) },
                    onDone = { uri ->
                        setResult(RESULT_OK, Intent().setData(uri))
                        finish()
                    }
                )
            }
        }
    }

    private fun shareImage(uri: Uri) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_image)))
    }
}

const val EXTRA_PRESERVE_SOURCE = "org.avium.screenshotedit.extra.PRESERVE_SOURCE"
