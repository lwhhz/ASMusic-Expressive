package com.kyant.backdrop.catalog.appstore.music

internal actual fun <T> platformSynchronized(
    lock: Any,
    block: () -> T,
): T = kotlin.synchronized(lock, block)
