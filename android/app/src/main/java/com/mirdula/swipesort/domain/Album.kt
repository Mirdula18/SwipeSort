package com.mirdula.swipesort.domain

import com.mirdula.swipesort.data.media.MediaItem

/** An album = a folder on the phone, e.g. name "Camera", relativePath "DCIM/Camera/". */
data class Album(
    val name: String,
    /** Folder path as MediaStore knows it, always ending with "/". */
    val relativePath: String,
    /** Newest photo in the album (for the thumbnail). Null for a new, still empty album. */
    val cover: MediaItem?,
    val count: Int,
)

/** Rules for names of new albums (docs/02_PRODUCT_SPEC.md section 4). */
object AlbumNames {
    const val MAX_LENGTH = 40
    private const val FORBIDDEN = "/\\:*?\"<>|"

    /** The name as it will be stored: without spaces at the start or end. */
    fun clean(raw: String): String = raw.trim()

    /** @return null when the name is fine, otherwise a short message for the user. */
    fun validate(raw: String): String? {
        val name = clean(raw)
        return when {
            name.isEmpty() -> "Type a name"
            name.length > MAX_LENGTH -> "Use $MAX_LENGTH characters or fewer"
            name.startsWith(".") -> "The name can't start with a dot"
            name.any { it in FORBIDDEN || it.isISOControl() } ->
                "These characters can't be used: / \\ : * ? \" < > |"
            else -> null
        }
    }

    /** Folder used for a brand-new album. */
    fun pathForNew(name: String): String = "Pictures/${clean(name)}/"
}
