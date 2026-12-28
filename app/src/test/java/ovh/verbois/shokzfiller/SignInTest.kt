package ovh.verbois.shokzfiller

import org.junit.Assert.assertEquals
import org.junit.Test
import ovh.verbois.shokzfiller.search.SignInStep
import ovh.verbois.shokzfiller.search.signInStep

class SignInTest {
    private val signedIn = "SAPISID=abc; SID=def"

    @Test
    fun theAccountPageLeadsBackToMusic() {
        assertEquals(SignInStep.OpenMusic, signInStep("https://myaccount.google.com/?pli=1", null))
        assertEquals(SignInStep.Done, signInStep("https://myaccount.google.com/", signedIn))
    }

    @Test
    fun itClosesOnceYouTubeHasTheSession() {
        assertEquals(SignInStep.Done, signInStep("https://music.youtube.com/", signedIn))
        assertEquals(SignInStep.Wait, signInStep("https://music.youtube.com/", "VISITOR=1"))
        assertEquals(SignInStep.Wait, signInStep("https://accounts.google.com/signin/challenge", signedIn))
    }
}
