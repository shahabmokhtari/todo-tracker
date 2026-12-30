package dev.onething.app.tv

import dev.onething.core.sync.PhoneSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Setting up sync with the remote: the token typed on the TV, and what the TV says (as TVStorageTests in Swift). */
class TvPairingTest {
    // Made up: right in shape only.
    private val token = "ghp_" + "a1B2".repeat(9)

    @Test
    fun `a token is kept without the spaces around it`() = assertEquals(TvPairing.Check.Ok(token), TvPairing.check("  $token\n"))

    @Test
    fun `no token asks for one`() = assertEquals(TvPairing.Check.Problem("Type or paste your GitHub token first."), TvPairing.check("  "))

    @Test
    fun `something else than a token is refused, saying what one looks like`() {
        for (typed in listOf("hello", "ghp_short", "ghp_" + "a b".repeat(12), "https://github.com/settings/tokens/new")) {
            assertEquals(typed, TvPairing.Check.Problem("That doesn’t look like a GitHub token. It starts with ghp_ or github_pat_."), TvPairing.check(typed))
        }
        assertTrue(TvPairing.check("github_pat_" + "a1B2".repeat(9)) is TvPairing.Check.Ok)
    }

    @Test
    fun `messages written for a phone say TV`() {
        assertEquals("Waiting for everything from your other devices before this TV's tasks go out. It tries again in a minute.", TvWords.of(PhoneSync.WAITING))
        assertEquals("Sign in to GitHub again.", TvWords.of("Sign in to GitHub again (Settings › Sync with your other devices)."))
        assertEquals("That task isn't on this TV", TvWords.of("That task isn't on this phone"))
        assertFalse(TvWords.of("This phone can't sync that way. Choose another in Settings › Sync with your other devices.").contains("hone"))
    }
}
