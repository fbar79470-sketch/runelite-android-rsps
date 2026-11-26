package net.runelite.mp.client

import android.content.Context
import java.io.File
import java.math.BigInteger
import java.util.Properties

/**
 * Points the app at a private server instead of Jagex's: a jav_config URL for RuneLite's
 * `--jav_config` option, and the RSA public modulus the game client must encrypt its login
 * with (patched into the prepared client by [PatchRsaModulusTask], as RSProx does for desktop).
 *
 * Read from `custom-server.properties` in the app's external files directory, so it can be
 * pushed with adb and needs no UI:
 *
 *     adb push custom-server.properties /sdcard/Android/data/net.runelite.mp/files/
 *
 * Keys:
 *     jav_config = http://192.168.1.20:43594/gateway/jav_config.ws
 *     modulus    = <hex RSA modulus of the server, as the gateway / RSProx target prints it>
 *
 * With no file the app behaves exactly as before. A file that exists but is invalid is an
 * error, never a silent fallback: falling back would sign the player in to the real game.
 */
internal data class CustomServer(val javConfigUrl: String, val modulusHex: String)
{
    companion object
    {
        const val FILE_NAME = "custom-server.properties"

        /** Where the config is looked for, for log messages. */
        fun file(context: Context): File = File(context.getExternalFilesDir(null) ?: context.filesDir, FILE_NAME)

        /** Null when no config file exists; throws [IllegalArgumentException] when it is unusable. */
        fun load(context: Context): CustomServer?
        {
            val f = file(context)
            if (!f.isFile) return null
            val props = Properties().apply { f.inputStream().use { load(it) } }

            val url = props.getProperty("jav_config")?.trim().orEmpty()
            require(url.startsWith("http://") || url.startsWith("https://")) {
                "$FILE_NAME: 'jav_config' must be an http(s) URL, got '$url'"
            }

            val raw = props.getProperty("modulus")?.trim().orEmpty().removePrefix("0x").replace(" ", "")
            val modulus = try { BigInteger(raw, 16) } catch (e: NumberFormatException) {
                throw IllegalArgumentException("$FILE_NAME: 'modulus' must be a hex number")
            }
            require(modulus.bitLength() in 512..4096) {
                "$FILE_NAME: 'modulus' is ${modulus.bitLength()} bits; expected an RSA modulus (512-4096 bits)"
            }
            return CustomServer(url, modulus.toString(16))
        }
    }
}
