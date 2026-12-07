package io.github.raccoon00.papyrus.core.util

import java.security.MessageDigest

fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

fun sha256Hex(value: String): String = sha256Hex(value.toByteArray(Charsets.UTF_8))
