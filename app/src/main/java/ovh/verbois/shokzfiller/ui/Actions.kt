package ovh.verbois.shokzfiller.ui

/** What screens need from the activity. */
class Actions(
    val chooseFolder: () -> Unit,
    /** Pick audio files and add them to the given headset folder. */
    val importFiles: (String?) -> Unit,
    val signIn: () -> Unit,
    val settings: () -> Unit,
    val tour: () -> Unit,
    /** Something was queued: show the transfers. */
    val sent: () -> Unit,
    val install: () -> Unit,
)
