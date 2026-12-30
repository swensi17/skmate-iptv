package tv.own.owntv.ui.components

/** How a film looks before its first picture: its drawn name in [logo], its [still]. [isAsked]: both are looked for. */
internal data class FilmFace(
    val name: String,
    val logo: String? = null,
    val still: String? = null,
    val line: String? = null,
    val isAsked: Boolean = false,
)
