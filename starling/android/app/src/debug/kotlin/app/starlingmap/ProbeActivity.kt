package app.starlingmap
import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import app.starlingmap.engine.*
import java.io.File
class ProbeActivity : Activity() {
  private fun say(s: String) { Log.i("PVX", " PVX $s") }
  override fun onCreate(b: Bundle?) { super.onCreate(b)
    val w = WebView(this); setContentView(w); w.settings.javaScriptEnabled = true
    say("webview " + WebView.getCurrentWebViewPackage()?.versionName)
    w.webViewClient = object : WebViewClient() { override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = WebResourceResponse("text/html", "utf-8", PAGE.byteInputStream()) }
    w.addJavascriptInterface(object { @JavascriptInterface fun err(s: String) = say("err $s")
      @JavascriptInterface fun done(json: String) { Thread { try {
        val o = Json.readObject(json)!!; val pk = Wire.unb64u(o["pk"])!!; val epk = Wire.unb64u(o["epk"])!!
        for (d in dataDir.listFiles()!!) say("dir ${d.name}")
        val t = System.nanoTime()
        val id = KeyImport.find(File(dataDir, "app_webview"), pk, epk)
        say("round ${o["n"]} import=${id != null} ms=${(System.nanoTime() - t) / 1000000} same=${id?.memberId == Wire.memberId(pk, epk)} alg=${id?.alg}")
        File(dataDir, "app_webview").walkTopDown().filter { it.path.contains("IndexedDB") && it.isFile }.forEach { say("file ${it.name} ${it.length()}") }
        if (id != null) { say("page sig verifies in kotlin=" + Wire.verify(id.alg, pk, Wire.unb64u(o["sig"])!!, "probe"))
          val eph = Crypto.ephemeral(); val ws = Crypto.sealTo(eph.privateKey, epk, "c", "m", Wire.utf8("hi"), "ctx")!!
          say("wrap opens=" + (Crypto.openSealed(id, eph.pub, "c", "m", ws, "ctx")?.let { String(it) }))
          val s = Wire.b64u(id.sign("back")); val g = Rekey.open(ByteArray(32) { 1 }, 0, 100); val k = g.ratchet.keyFor(100, "m", 60000000)!!
          val se = Crypto.seal(k, g.channel, "m", 100, 5, mapOf("a" to 1L)); say("seal opens=" + Crypto.open(k, g.channel, "m", 100, 5, se.n, se.c))
          runOnUiThread { w.evaluateJavascript("back('$s')", null) } }
      } catch (e: Throwable) { say("throw $e") } }.start() } }, "N")
    w.loadUrl("https://appassets.androidplatform.net/x.html") }
  companion object { val PAGE = """<script>
const enc=a=>btoa(String.fromCharCode(...new Uint8Array(a))).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');let v;const S=crypto.subtle;
window.back=async s=>{const p=await S.importKey('raw',v.pk,window.P,false,['verify']);const d=Uint8Array.from(atob(s.replaceAll('-','+').replaceAll('_','/')),c=>c.charCodeAt(0));N.err('kotlin sig verifies in page='+await S.verify(window.P,p,d,new TextEncoder().encode('back')))};
(async()=>{try{const db=await new Promise((r,j)=>{const o=indexedDB.open('probe'+Date.now(),1);o.onupgradeneeded=()=>o.result.createObjectStore('kv');o.onsuccess=()=>r(o.result);o.onerror=j});
let P={name:'Ed25519'},a;try{a=await S.generateKey(P,false,['sign','verify'])}catch{P={name:'ECDSA',namedCurve:'P-256',hash:'SHA-256'};a=await S.generateKey(P,false,['sign','verify'])}window.P=P;const d=await S.generateKey({name:'ECDH',namedCurve:'P-256'},false,['deriveBits']);
v={alg:'ed25519',privateKey:a.privateKey,ecdhPrivate:d.privateKey,pk:new Uint8Array(await S.exportKey('raw',a.publicKey)),epk:new Uint8Array(await S.exportKey('raw',d.publicKey))};
for(let n=1;n<4;n++){await new Promise((r,j)=>{const t=db.transaction('kv','readwrite',{durability:'strict'});t.objectStore('kv').put(v,'identity');t.oncomplete=r;t.onerror=j});
N.done(JSON.stringify({n,pk:enc(v.pk),epk:enc(v.epk),sig:enc(await S.sign(P,v.privateKey,new TextEncoder().encode('probe')))}));await new Promise(r=>setTimeout(r,4000))}}catch(e){N.err(String(e))}})()</script>""" }
}
