package dev.klaiber.cirrus.ui

private val heading = Regex("""^#{1,6}\s+""")
private val link = Regex("""!?\[([^]]+)]\([^)]+\)""")
private val emphasis = Regex("""(\*\*|__|`)(.+?)\1""")
private val lineBreaks = Regex("""\s+""")

/** One compact line in the drawer, including for chats that begin with a heading or code block. */
internal fun conversationPreview(message: String): String {
    val lines = message.take(512).lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("```") }
    val text = lines.joinToString(" ") { it.replaceFirst(heading, "") }
    return text.replace(link, "$1").replace(emphasis, "$2").replace(lineBreaks, " ").trim()
}
