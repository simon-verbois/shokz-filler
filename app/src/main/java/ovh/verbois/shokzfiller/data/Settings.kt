package ovh.verbois.shokzfiller.data

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ovh.verbois.shokzfiller.books.Connection
import ovh.verbois.shokzfiller.core.BookOptions

/** Everything the Settings page saves. */
data class Config(
    /** Empty: follow the connection. */
    val region: String = "",
    val sameAudioYoutube: Boolean = false,
    val sameAudioBooks: Boolean = false,
    val sameAudioLocal: Boolean = false,
    val books: BookOptions = BookOptions(),
    val checkUpdates: Boolean = true,
)

class Settings(private val preferences: SharedPreferences) {
    private val state = MutableStateFlow(load())
    val config = state.asStateFlow()

    private fun load(): Config {
        val p = preferences
        val books =
            BookOptions(
                p.getBoolean("announce", true),
                p.getString("template", null) ?: BookOptions.DEFAULT_ANNOUNCEMENT,
                p.getString("voice", null) ?: "fr",
                p.getInt("rate", 100),
                p.getBoolean("announceChapters", true),
                p.getString("chapterTemplate", null) ?: BookOptions.DEFAULT_CHAPTER,
            )
        return Config(
            p.getString("region", null).orEmpty(),
            p.getBoolean("monoYoutube", false),
            p.getBoolean("monoBooks", false),
            p.getBoolean("monoLocal", false),
            books.takeIf { runCatching { it.validate() }.isSuccess } ?: BookOptions(),
            p.getBoolean("checkUpdates", true),
        )
    }

    fun save(config: Config) {
        config.books.validate()
        preferences.edit {
            putString("region", config.region)
            putBoolean("monoYoutube", config.sameAudioYoutube)
            putBoolean("monoBooks", config.sameAudioBooks)
            putBoolean("monoLocal", config.sameAudioLocal)
            putBoolean("announce", config.books.announce)
            putString("template", config.books.template)
            putString("voice", config.books.voice)
            putInt("rate", config.books.rate)
            putBoolean("announceChapters", config.books.announceChapters)
            putString("chapterTemplate", config.books.chapterTemplate)
            putBoolean("checkUpdates", config.checkUpdates)
        }
        state.value = config
    }

    fun bookConnection(): Connection? {
        val server = value("server") ?: return null
        val token = value("token") ?: return null
        return Connection(server, value("user").orEmpty(), token, value("bookRefreshToken"))
    }

    fun saveBookConnection(connection: Connection?) {
        preferences.edit {
            putString("server", connection?.server)
            putString("user", connection?.username)
            putString("token", connection?.token)
            putString("bookRefreshToken", connection?.refreshToken)
        }
    }

    fun flag(name: String) = preferences.getBoolean(name, false)

    fun value(name: String): String? = preferences.getString(name, null)

    fun put(name: String, value: String?) = preferences.edit { if (value == null) remove(name) else putString(name, value) }

    fun put(name: String, value: Boolean) = preferences.edit { putBoolean(name, value) }
}
