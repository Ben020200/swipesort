package app.swipesort.domain

fun item(id: Long, size: Long = 1_000_000L, path: String = "DCIM/Camera/") = MediaItem(
    id = id,
    volume = "external_primary",
    uri = "content://media/external_primary/images/media/$id",
    displayName = "IMG_$id.jpg",
    relativePath = path,
    sizeBytes = size,
    width = 4000,
    height = 3000,
    mimeType = "image/jpeg",
    date = 1_600_000_000_000L + id,
    dateIsTaken = true,
)

val ALBUMS = AlbumConfig(up = Album("Pictures/Best/"), down = Album("Pictures/Family/"))

/** Deterministic clock for tests. */
class FakeClock(var now: Long = 1_700_000_000_000L) : () -> Long {
    override fun invoke(): Long = now++
}
