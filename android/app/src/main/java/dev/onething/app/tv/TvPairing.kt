package dev.onething.app.tv

/**
 * Setting up sync on the TV: the same private gist the phones use, with a GitHub token typed on the TV (or pasted from
 * a phone that's the TV's remote). The same steps as the Apple TV's (TVPairing in OneThingTV).
 */
object TvPairing {
    sealed interface Check {
        /** The token as it will be kept. */
        data class Ok(val token: String) : Check

        data class Problem(val why: String) : Check
    }

    private val shape = Regex("(ghp_|github_pat_|gho_|ghu_)[A-Za-z0-9_]+")

    /** The token as it will be kept, or what's wrong with it. */
    fun check(token: String): Check {
        val clean = token.trim()
        return when {
            clean.isEmpty() -> Check.Problem("Type or paste your GitHub token first.")
            clean.length < 20 || !shape.matches(clean) -> Check.Problem("That doesn’t look like a GitHub token. It starts with ghp_ or github_pat_.")
            else -> Check.Ok(clean)
        }
    }

    /** Steps on the Sync screen, in order. */
    val steps = listOf(
        "On your phone or computer, scan the code to make a GitHub token that can only use gists (or use the one your phone already syncs with).",
        "Select GitHub token below and type it. With your phone as the remote (the Google TV app), you can paste it from the phone’s keyboard.",
        "Use the same library name as your other devices (OneThing unless you changed it).",
    )
}

/** The app's messages are written for a phone; on the TV they say "TV". */
object TvWords {
    fun of(text: String): String = text
        .replace(" (Settings › Sync with your other devices)", "")
        .replace("Settings › Sync with your other devices", "Sync")
        .replace("another phone", "another device")
        .replace("this phone", "this TV")
        .replace("This phone", "This TV")
}
