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
        PageHost.evalAwake(
            "globalThis.__bliskoEngine && __bliskoEngine.command(" +
                JSONObject.quote(name) + "," + JSONObject.quote(args.toString()) + ")",
        )
    }

    private val pending = java.util.concurrent.ConcurrentHashMap<String, (String) -> Unit>()
    private val seq = java.util.concurrent.atomic.AtomicLong()

    // A read that answers later (history). The page calls onEngineReply with
    // the same token; the callback runs on the bridge thread.
    fun query(name: String, args: JSONObject = JSONObject(), reply: (String) -> Unit) {
        val token = "q" + seq.incrementAndGet()
        if (pending.size > 32) pending.clear()
        pending[token] = reply
        PageHost.evalAwake(
            "globalThis.__bliskoEngine && __bliskoEngine.query(" + JSONObject.quote(token) + "," +
                JSONObject.quote(name) + "," + JSONObject.quote(args.toString()) + ")",
        )
    }

    fun reply(token: String, json: String) {
        pending.remove(token)?.let { cb -> runCatching { cb(json) } }
    }

    // A circle of 16 with every field at its longest stays far below this.
    const val MAX_SNAPSHOT = 64 * 1024
}
