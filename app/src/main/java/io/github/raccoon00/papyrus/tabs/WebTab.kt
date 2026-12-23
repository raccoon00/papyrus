package io.github.raccoon00.papyrus.tabs

data class WebTab(
    val id: Long,
    val url: String,
    val title: String = "",
    val pinned: Boolean = false,
) {
    val displayTitle: String
        get() {
            val pageTitle = title.trim()
            if (pageTitle.isNotBlank() &&
                !pageTitle.startsWith("http://", ignoreCase = true) &&
                !pageTitle.startsWith("https://", ignoreCase = true)
            ) {
                return pageTitle
            }
            return url.substringAfter("://", url)
                .substringBefore('/')
                .removePrefix("www.")
        }
}
