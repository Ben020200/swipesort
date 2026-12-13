package app.swipesort.domain

object NameCollision {
    /**
     * Returns [name] if it is free in [existingLowercase], otherwise "base_1.ext", "base_2.ext", ...
     * Matching is case-insensitive because shared storage is case-insensitive.
     */
    fun resolve(name: String, existingLowercase: Set<String>): String {
        if (name.lowercase() !in existingLowercase) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while ("${base}_$i$ext".lowercase() in existingLowercase) i++
        return "${base}_$i$ext"
    }
}
