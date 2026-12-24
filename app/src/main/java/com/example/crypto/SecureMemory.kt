package com.example.crypto

/**
 * Handles secure memory operations.
 * Android JVM (ART) limitations: 
 * We cannot force the Garbage Collector to immediately destroy objects,
 * nor can we pin memory reliably in pure Kotlin without JNI.
 * Best effort: Use ByteArray/CharArray for sensitive data and overwrite them with zeros
 * before they go out of scope. Avoid Strings for Secrets.
 */
object SecureMemory {
    
    fun clear(data: ByteArray?) {
        if (data == null) return
        for (i in data.indices) {
            data[i] = 0
        }
    }

    fun clear(data: CharArray?) {
        if (data == null) return
        for (i in data.indices) {
            data[i] = '\u0000'
        }
    }
}
