package com.ahmed.majra

/**
 * One place for repository and contact settings.
 * Leave a value empty ("") to hide the matching button in the app.
 */
object AppConfig {
    /** Your GitHub user name, e.g. "ahmed123". Empty = hide the "source code" button. */
    const val GITHUB_OWNER = ""
    const val GITHUB_REPO = "majra"

    const val CONTACT_EMAIL = ""
    const val CONTACT_TELEGRAM = ""
    const val CONTACT_WEBSITE = ""

    val sourceUrl: String
        get() = if (GITHUB_OWNER.isBlank()) "" else "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
}
