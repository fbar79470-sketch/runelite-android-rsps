package net.runelite.mp.client

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File
import java.math.BigInteger
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream

/**
 * Swaps the game client's login RSA public modulus for a private server's, which is what
 * RSProx does to the desktop client. The official modulus is a long numeric string constant
 * in the client (hex, or decimal, depending on how it is written); every such constant is
 * replaced with [modulusHex], rendered in the same radix. Nothing else in the jar changes.
 *
 * Like the other transforms this fails hard when it finds nothing: an unpatched client boots
 * and then only fails at login, which is miserable to debug.
 */
internal class PatchRsaModulusTask
{
    lateinit var inputJar: File
    lateinit var outputJar: File

    /** The server's RSA modulus, hex. */
    lateinit var modulusHex: String

    /** The private server's host. It takes the place of "127.0.0.1" in the client's allowed-host check. */
    lateinit var serverHost: String

    private var hostsReplaced = 0

    private var replaced = 0
    private val touched = sortedSetOf<String>()
    private val skippedLengths = sortedSetOf<Int>()

    fun run()
    {
        val modulus = BigInteger(modulusHex, 16)
        val asHex = modulus.toString(16)
        val asDec = modulus.toString(10)
        outputJar.parentFile.mkdirs()

        JarFile(inputJar).use { input ->
            JarOutputStream(outputJar.outputStream().buffered()).use { output ->
                for (entry in input.entries())
                {
                    if (entry.isDirectory) continue
                    val bytes = input.getInputStream(entry).use { it.readBytes() }
                    output.putNextEntry(JarEntry(entry.name))
                    output.write(if (entry.name.endsWith(".class")) rewrite(entry.name, bytes, asHex, asDec) else bytes)
                    output.closeEntry()
                }
            }
        }

        require(hostsReplaced > 0) { "patchServerHost: no host check found in ${inputJar.name}" }
        android.util.Log.i("ClientPreparer", "patchServerHost: allowed $serverHost in $hostsReplaced place(s)")

        require(replaced > 0) {
            "patchRsaModulus: no RSA modulus constant found in ${inputJar.name}. " +
                "The client may keep it in another form this revision; look for a " +
                "BigInteger(String, 16) constant in the login code. " +
                "Long string constants seen but not recognised, by length: ${skippedLengths.toList()}"
        }
        android.util.Log.i("ClientPreparer", "patchRsaModulus: replaced $replaced constant(s) in ${touched.toList()}")
    }

    private fun rewrite(className: String, bytes: ByteArray, asHex: String, asDec: String): ByteArray
    {
        val cr = ClassReader(bytes)
        // Copies the reader's constant pool and leaves code untouched: swapping one string
        // for another changes neither stack depth nor frames.
        val cw = ClassWriter(cr, 0)

        fun swap(value: Any?): Any?
        {
            val s = value as? String ?: return value
            if (s == "127.0.0.1")
            {
                hostsReplaced++
                return serverHost
            }
            val replacement = when
            {
                // Digits only and long: a decimal modulus (a hex one of this length with no
                // a-f digit is vanishingly unlikely).
                s.length in 150..700 && s.all { it in '0'..'9' } -> asDec
                s.length in 128..1024 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } -> asHex
                else -> null
            }
            if (replacement == null)
            {
                if (s.length >= 128) skippedLengths.add(s.length)
                return value
            }
            replaced++
            touched.add(className)
            return replacement
        }

        cr.accept(object : ClassVisitor(Opcodes.ASM9, cw)
        {
            // `static final String` constants live in a ConstantValue attribute, not in code.
            override fun visitField(access: Int, name: String?, descriptor: String?, signature: String?, value: Any?): FieldVisitor? =
                super.visitField(access, name, descriptor, signature, swap(value))

            override fun visitMethod(
                access: Int,
                name: String?,
                descriptor: String?,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor?
            {
                val delegate = super.visitMethod(access, name, descriptor, signature, exceptions)
                return object : MethodVisitor(Opcodes.ASM9, delegate)
                {
                    override fun visitLdcInsn(value: Any?) = super.visitLdcInsn(swap(value))
                }
            }
        }, 0)
        return cw.toByteArray()
    }
}
