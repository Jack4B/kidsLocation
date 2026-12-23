package app.starlingmap

import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

// The native side of the engine surface (app/js/engine.js). The page keeps
// every key and the whole protocol; this only holds the newest plain
// snapshot it pushed and forwards named commands back. A native screen
// (Compose) reads `latest` and listens; it never sees a key or a link.
object Engine {

    @Volatile
    var latest: String = ""
        private set

    private val listeners = CopyOnWriteArrayList<(String) -> Unit>()

    fun listen(l: (String) -> Unit): () -> Unit {
        listeners.add(l)
        latest.takeIf { it.isNotEmpty() }?.let(l)
        return { listeners.remove(l) }
    }

    // From the page, through StarlingBridge.onEngineState.
    fun publish(json: String) {
        if (json.length > MAX_SNAPSHOT || !json.startsWith("{")) return
        latest = json
        for (l in listeners) runCatching { l(json) }
    }

    // To the page. Name and args travel only as JSONObject.quote'd strings;
    // engine.js refuses unknown names and checks the args itself.
    fun command(name: String, args: JSONObject = JSONObject()) {
        PageHost.eval(
            "globalThis.__bliskoEngine && __bliskoEngine.command(" +
                JSONObject.quote(name) + "," + JSONObject.quote(args.toString()) + ")",
        )
    }

    // A circle of 16 with every field at its longest stays far below this.
    const val MAX_SNAPSHOT = 64 * 1024
}
