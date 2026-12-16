package app.lite

import org.json.JSONObject

// Профили живут в памяти процесса: Activity может пересоздаваться (например,
// при смене темы), а данные остаются на месте — без повторной расшифровки файла.
object Data {
    @Volatile var loaded = false
        private set

    val profiles = mutableListOf<JSONObject>()

    fun setLoaded(list: List<JSONObject>) = synchronized(profiles) {
        profiles.clear()
        profiles.addAll(list)
        loaded = true
    }
}
