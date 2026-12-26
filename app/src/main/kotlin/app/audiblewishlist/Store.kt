package app.audiblewishlist

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/** One value kept in a JSON file. An unreadable file is set aside, not overwritten. */
open class Saved<T>(private val file: File, private val kind: KSerializer<T>, empty: T) {
    private val state = MutableStateFlow(read() ?: empty)
    val flow: StateFlow<T> get() = state
    val value: T get() = state.value

    private fun read(): T? = try {
        if (file.exists()) lenient.decodeFromString(kind, file.readText()) else null
    } catch (error: SerializationException) {
        file.renameTo(File(file.path + ".broken"))
        null
    }

    @Synchronized fun update(change: (T) -> T): T {
        val next = change(state.value)
        val temporary = File(file.path + ".new")
        temporary.writeText(lenient.encodeToString(kind, next))
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        state.value = next
        return next
    }
}
