package tachiyomi.domain.manga.model

enum class EditedMangaField {
    TITLE,
    AUTHOR,
    ARTIST,
    DESCRIPTION,
    GENRE,
    STATUS,
    ;

    fun key(mangaId: Long): String = "$mangaId:$name"

    companion object {
        fun of(mangaId: Long, stored: Set<String>): Set<EditedMangaField> {
            return entries.filterTo(mutableSetOf()) { it.key(mangaId) in stored }
        }
    }
}
