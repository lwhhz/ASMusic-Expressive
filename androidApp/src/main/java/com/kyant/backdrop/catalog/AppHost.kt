package com.kyant.backdrop.catalog

/**
 * The small set of Activity capabilities the application-scoped playback runtime
 * needs. Both the classic glass entry point and the isolated Expressive entry point
 * register themselves here so the runtime never reaches for a concrete Activity.
 */
interface AppHost {
    fun requestMediaPermission(
        permission: String,
        onResult: (Boolean) -> Unit,
    )

    fun launchScriptPicker()

    fun sendAppToBack()

    companion object {
        @Volatile
        private var currentHost: AppHost? = null

        val current: AppHost?
            get() = currentHost

        fun register(host: AppHost) {
            currentHost = host
        }

        fun unregister(host: AppHost) {
            if (currentHost === host) currentHost = null
        }
    }
}
