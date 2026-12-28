package ovh.verbois.shokzfiller.search

import java.net.URI

enum class SignInStep { Wait, OpenMusic, Done }

/**
 * What to do once a page of Google's sign-in has loaded. Google does not always follow up to
 * YouTube Music: it may leave the reader on the account page.
 */
fun signInStep(url: String, youtubeCookies: String?): SignInStep {
    val host = runCatching { URI(url).host }.getOrNull().orEmpty()
    // Signing in is still going on there, whatever cookies are already set.
    if (host == "accounts.google.com") return SignInStep.Wait
    if (youtubeCookies != null && authorization(youtubeCookies, 0) != null) return SignInStep.Done
    return if (host == "myaccount.google.com" || host == "www.google.com") SignInStep.OpenMusic else SignInStep.Wait
}
