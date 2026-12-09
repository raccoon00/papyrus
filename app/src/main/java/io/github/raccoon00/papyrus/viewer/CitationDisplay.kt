package io.github.raccoon00.papyrus.viewer

/**
 * Returns the reference text with its numeric marker shown exactly once.
 *
 * Numbered reference entries are extracted with their marker already present
 * ("[1] T. Brown ..."), so prepending the citation number again produces
 * "[1] [1] ..." in the citation chooser.
 */
internal fun citationReferenceText(citationNumber: Int?, rawText: String): String {
    val text = rawText.trim()
    val number = citationNumber ?: return text
    val marker = Regex("""^(?:\[\s*$number\s*]|$number\s*[.)])\s*""")
    return if (marker.containsMatchIn(text)) text else "[$number] $text"
}
