package com.yhchat.canary.data.store

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore.Audio.Media
import com.yhchat.canary.data.model.SavedAudioItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Device audio is selected by content URI. Scoped storage need not expose its raw path. */
class SavedAudioStore @Inject constructor(@ApplicationContext context: Context) {
    private val resolver = context.contentResolver

    suspend fun list(): List<SavedAudioItem> = withContext(Dispatchers.IO) {
        val collection = Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(Media._ID, Media.DISPLAY_NAME, Media.DURATION, Media.SIZE, Media.DATE_ADDED)
        try {
            resolver.query(collection, columns, null, null, "${Media.DATE_ADDED} DESC")?.use { cursor ->
                val id = cursor.getColumnIndexOrThrow(Media._ID)
                val name = cursor.getColumnIndexOrThrow(Media.DISPLAY_NAME)
                val duration = cursor.getColumnIndexOrThrow(Media.DURATION)
                val size = cursor.getColumnIndexOrThrow(Media.SIZE)
                val date = cursor.getColumnIndexOrThrow(Media.DATE_ADDED)
                buildList {
                    while (cursor.moveToNext()) {
                        ensureActive()
                        add(SavedAudioItem(
                            uri = ContentUris.withAppendedId(collection, cursor.getLong(id)),
                            displayName = cursor.getString(name).orEmpty(),
                            duration = cursor.getLong(duration),
                            size = cursor.getLong(size),
                            dateAdded = cursor.getLong(date)
                        ))
                    }
                }
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // Permission revocation or an unavailable media provider must not break TTS.
            emptyList()
        }
    }
}
