package dev.klaiber.cirrus.domain

/** Disclose only the OS family to the model. */
internal object DesktopPlatform {
    val name = family(System.getProperty("os.name", ""))

    fun family(os: String) = when {
        os.startsWith("Windows", true) -> "Windows"
        os.startsWith("Mac", true) || os.equals("Darwin", true) -> "macOS"
        os.startsWith("Linux", true) -> "Linux"
        else -> "unknown desktop OS"
    }
}
