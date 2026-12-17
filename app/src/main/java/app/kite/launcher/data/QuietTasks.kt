package app.kite.launcher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One to-do. [doneAt] is when it was ticked off, or 0. */
data class QuietTask(val id: Long, val text: String, val doneAt: Long = 0L) {
    val done: Boolean get() = doneAt > 0L
}

/** Quiet mode's short to-do list. It stays on the phone; ticked tasks clear themselves the next day. */
object QuietTasks {
    private const val MAX_LENGTH = 120
    private val _tasks = MutableStateFlow<List<QuietTask>>(emptyList())
    val tasks: StateFlow<List<QuietTask>> = _tasks.asStateFlow()

    private fun prefs(context: Context) = context.getSharedPreferences("quiet_tasks", Context.MODE_PRIVATE)

    fun load(context: Context, midnight: Long) {
        _tasks.value = current(decode(prefs(context).getString("tasks", null)), midnight)
    }

    fun add(context: Context, text: String) {
        val clean = text.trim().take(MAX_LENGTH)
        if (clean.isEmpty()) return
        save(context, _tasks.value + QuietTask((_tasks.value.maxOfOrNull { it.id } ?: 0L) + 1L, clean))
    }

    /** New wording; an empty one removes the task. */
    fun edit(context: Context, id: Long, text: String) {
        val clean = text.trim().take(MAX_LENGTH)
        save(context, if (clean.isEmpty()) _tasks.value.filterNot { it.id == id } else _tasks.value.map { if (it.id == id) it.copy(text = clean) else it })
    }

    fun toggle(context: Context, id: Long, now: Long = System.currentTimeMillis()) =
        save(context, _tasks.value.map { if (it.id == id) it.copy(doneAt = if (it.done) 0L else now) else it })

    private fun save(context: Context, list: List<QuietTask>) {
        _tasks.value = list
        prefs(context).edit().putString("tasks", encode(list)).apply()
    }

    /** Tasks ticked before today are gone. */
    fun current(list: List<QuietTask>, midnight: Long) = list.filter { !it.done || it.doneAt >= midnight }

    /** Open tasks first, in the order you wrote them, then the ones you finished. */
    fun ordered(list: List<QuietTask>) = list.filter { !it.done } + list.filter { it.done }.sortedByDescending { it.doneAt }

    private fun encode(list: List<QuietTask>): String =
        JSONArray().apply { list.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.doneAt)) } }.toString()

    private fun decode(json: String?): List<QuietTask> = runCatching {
        val a = JSONArray(json ?: return emptyList())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { QuietTask(it.getLong("id"), it.getString("text"), it.optLong("done")) } }
    }.getOrDefault(emptyList())
}
