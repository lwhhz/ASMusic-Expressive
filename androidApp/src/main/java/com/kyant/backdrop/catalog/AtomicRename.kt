package com.kyant.backdrop.catalog

import android.system.ErrnoException
import android.system.Os
import java.io.File
import java.io.IOException

/**
 * POSIX rename that atomically replaces [target] when both files share a directory.
 * Stores accept this as a constructor default so JVM unit tests can inject [jvmRename].
 */
internal fun posixRename(
    source: File,
    target: File,
) {
    try {
        Os.rename(source.absolutePath, target.absolutePath)
    } catch (error: ErrnoException) {
        if (!source.renameTo(target)) {
            source.delete()
            throw IOException("rename failed", error)
        }
    }
}

/** JVM test replacement for [posixRename]; `android.system.Os` is a no-op stub off-device. */
internal fun jvmRename(
    source: File,
    target: File,
) {
    if (!source.renameTo(target)) {
        source.delete()
        throw IOException("rename failed")
    }
}
