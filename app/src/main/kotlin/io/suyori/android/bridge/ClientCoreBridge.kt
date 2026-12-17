package io.suyori.android.bridge

import io.suyori.core.ClientCapabilities
import io.suyori.core.OfflineProgressQueue
import io.suyori.core.PkcePair
import io.suyori.core.PlayerCapabilities
import io.suyori.core.WatchTogetherClockSync

/**
 * Bridge contract connecting Android UI layers to `suyori-client-core`.
 *
 * When a UniFFI-compiled `libsuyori_client_core.so` artifact is bundled under `src/main/jniLibs`,
 * [detectRuntimeBackend] reports `UNIFFI_NATIVE` and routes calls through generated UniFFI bindings.
 * Otherwise, it transparently uses the parity pure-Kotlin `:core-client` implementation.
 */
object ClientCoreBridge {
    enum class Backend {
        UNIFFI_NATIVE,
        KOTLIN_CORE_CLIENT,
    }

    private const val NATIVE_LIB_NAME = "suyori_client_core"

    fun detectRuntimeBackend(): Backend =
        runCatching {
            System.loadLibrary(NATIVE_LIB_NAME)
            Backend.UNIFFI_NATIVE
        }.getOrDefault(Backend.KOTLIN_CORE_CLIENT)

    fun capabilitiesForDevice(
        clientId: String,
        isAndroidTv: Boolean,
        preferLibmpv: Boolean,
    ): ClientCapabilities =
        when {
            isAndroidTv -> PlayerCapabilities.androidTvCapabilities(clientId, useLibmpv = preferLibmpv)
            preferLibmpv -> PlayerCapabilities.androidLibmpvCapabilities(clientId)
            else -> PlayerCapabilities.androidMedia3Capabilities(clientId)
        }

    fun newPkcePair(): PkcePair = PkcePair.generate()

    fun newOfflineQueue(): OfflineProgressQueue = OfflineProgressQueue()

    fun newWatchTogetherSync(): WatchTogetherClockSync = WatchTogetherClockSync()
}
