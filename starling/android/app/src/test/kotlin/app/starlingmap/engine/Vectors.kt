package app.starlingmap.engine

import java.io.File
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec

typealias Obj = Map<String, Any?>

// The same files test/vectors.test.mjs replays against the page. Gradle runs
// the tests in android/app.
object Vectors {
    fun load(name: String): Obj = Json.readObject(File("../../test/vectors/$name.json").readText())!!

    fun bytes(hex: Any?): ByteArray = (hex as String).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun b64(v: Any?): ByteArray = Wire.unb64u(v)!!

    fun ecPrivate(pkcs8: String): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(b64(pkcs8)))

    // The frozen test keys of tools/gen-vectors.mjs: signing seed, agreement key.
    private val KEYS = mapOf(
        "A" to Pair(
            "MC4CAQAwBQYDK2VwBCIEIFTG9yC3uHs0GcSYz-Bd-uUfzLDJ-jfsUFJrxXpTslUU",
            "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg09_ycQehVMRJblO_2Io5GUF-TtzQk9xqakW9wY7KYC-hRANCAAQn9XGgpcnXc1t3i-zxwC5hpekTOxf-c9JRXHlCZdFY8HLxUZJtOnsEbwZQgRbJMc_AJbXfeRFaPKsWcRxHntzZ",
        ),
        "B" to Pair(
            "MC4CAQAwBQYDK2VwBCIEIJrvb8mzp_oDNrS8w21mlMyibtjUJVmMGui1pvnZoXaY",
            "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQgME_l18LUcwrkrcvLRibj_AsjQv68fOt_rU0jCznLdpehRANCAASuuJtXQqTwr703JGsjX3deKsCnF6Elt7Q-hEDJdiDiW8AaZkuf0ArPSzdikzr6_Pfc0MWYCznpI_smhEOt8RMC",
        ),
        "C" to Pair(
            "MC4CAQAwBQYDK2VwBCIEINiw473oGD-HwTm899oJPsQHlpJJuuNQEpgo-wsR9TgR",
            "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQgixzMTYy8CWT_UMeqsede_AIh8C0zejRahM5H4pR1CgyhRANCAAS5THdMBaF0cPLNEQPOeA1S3qAz27Xe3v9q4N0y1EPYnt6sxdwgBC_2M99mReI947B0Ai2olUNarIhPbxk6y8I1",
        ),
    )

    private val members by lazy { load("session").list("members").associateBy { it["label"] } }

    fun member(label: String): Obj = members.getValue(label)

    fun signingBlob(label: String): ByteArray = b64(KEYS.getValue(label).first)

    fun agreementBlob(label: String): ByteArray = b64(KEYS.getValue(label).second)

    fun identity(label: String): Identity {
        val (sk, ecdh) = KEYS.getValue(label)
        // An Ed25519 pkcs8 blob ends with the 32-byte seed.
        return Identity.ed25519(b64(sk).takeLast(32).toByteArray(), b64(member(label)["epk"]), ecPrivate(ecdh))
    }
}

@Suppress("UNCHECKED_CAST")
fun Obj.list(k: String) = this[k] as List<Obj>

@Suppress("UNCHECKED_CAST")
fun Obj.obj(k: String) = this[k] as Obj

fun Obj.str(k: String) = this[k] as String

fun Obj.long(k: String) = this[k] as Long
