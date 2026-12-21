package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.MangaDexUserAgentInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import exh.log.EHLogLevel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import logcat.LogPriority
import okhttp3.Cache
import okhttp3.CompressionInterceptor
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Gzip
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.brotli.Brotli
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.zstd.Zstd
import okio.IOException
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.random.Random

/* SY --> */ open /* SY <-- */ class NetworkHelper(
    private val context: Context,
    private val preferences: NetworkPreferences,
) {

    /* SY --> */ open /* SY <-- */val cookieJar = AndroidCookieJar()

    // KMK -->
    private val sharedConnectionPool = ConnectionPool(16, 2, TimeUnit.MINUTES)
    // KMK <--

    /**
     * Timeout in unit of seconds.
     */
    private /* KMK --> */ fun /* KMK <-- */ clientBuilder(
        // KMK -->
        connectTimeout: Long = 30,
        readTimeout: Long = 30,
        callTimeout: Long = 120,
        // KMK <--
    ): OkHttpClient.Builder = run {
        val builder = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            // KMK -->
            .connectTimeout(connectTimeout, TimeUnit.SECONDS)
            .readTimeout(readTimeout, TimeUnit.SECONDS)
            .callTimeout(callTimeout, TimeUnit.SECONDS)
            .connectionPool(sharedConnectionPool)
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 10
                },
            )
            // KMK <--
            .cache(
                Cache(
                    directory = File(context.cacheDir, "network_cache"),
                    // KMK -->
                    maxSize = 25L * 1024 * 1024, // 25 MiB
                    // KMK <--
                ),
            )
            .addInterceptor(UncaughtExceptionInterceptor())
            // KMK -->
            .addUserAgentInterceptors(::defaultUserAgentProvider)
            .addInterceptor(CompressionInterceptor(Zstd, Brotli, Gzip))
        // KMK <--

        // KMK -->
        if (EHLogLevel.isExtraLogging()) {
            // KMK <--
            val httpLoggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.HEADERS
            }
            builder.addNetworkInterceptor(httpLoggingInterceptor)
        }

        when (preferences.dohProvider.get()) {
            PREF_DOH_CLOUDFLARE -> builder.dohCloudflare()
            PREF_DOH_GOOGLE -> builder.dohGoogle()
            PREF_DOH_ADGUARD -> builder.dohAdGuard()
            PREF_DOH_QUAD9 -> builder.dohQuad9()
            PREF_DOH_ALIDNS -> builder.dohAliDNS()
            PREF_DOH_DNSPOD -> builder.dohDNSPod()
            PREF_DOH_360 -> builder.doh360()
            PREF_DOH_QUAD101 -> builder.dohQuad101()
            PREF_DOH_MULLVAD -> builder.dohMullvad()
            PREF_DOH_CONTROLD -> builder.dohControlD()
            PREF_DOH_NJALLA -> builder.dohNajalla()
            PREF_DOH_SHECAN -> builder.dohShecan()
            else -> builder
        }
    }

    /* SY --> */ open /* SY <-- */ val client /* KMK --> */ by lazy /* KMK <-- */ {
        clientBuilder()
            .addInterceptor(
                CloudflareInterceptor(context, cookieJar, ::defaultUserAgentProvider),
            )
            .build()
    }

    // KMK -->
    fun evictIdleConnections() {
        sharedConnectionPool.evictAll()
    }
    // KMK <--

    // KMK -->
    /**
     * Timeout in unit of seconds.
     */
    private fun clientWithTimeOut(
        connectTimeout: Long = 30,
        readTimeout: Long = 30,
        callTimeout: Long = 120,
    ) = client.newBuilder()
        .connectTimeout(connectTimeout, TimeUnit.SECONDS)
        .readTimeout(readTimeout, TimeUnit.SECONDS)
        .callTimeout(callTimeout, TimeUnit.SECONDS)
        .build()

    /**
     * Allow to download a big file with retry & resume capability because
     * normally it would get a Timeout exception.
     */
    suspend fun downloadFileWithResume(url: String, outputFile: File, progressListener: ProgressListener) {
        val client = clientWithTimeOut(
            callTimeout = 120,
        )

        var downloadedBytes: Long

        var attempt = 0

        while (attempt < MAX_RETRY) {
            currentCoroutineContext().ensureActive()
            try {
                // Check how much has already been downloaded
                downloadedBytes = outputFile.length()
                val headers = Headers.Builder().apply {
                    if (downloadedBytes > 0L) {
                        add("Range", "bytes=$downloadedBytes-")
                    }
                }.build()
                val request = GET(
                    url = url,
                    headers = headers,
                )

                var failed = false
                val call = client.newCachelessCallWithProgress(request, progressListener)
                val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                    if (cause != null) {
                        call.cancel()
                    }
                }
                try {
                    call.await().use { response ->
                        if (response.isSuccessful || response.code == 206) { // 206 indicates partial content
                            // Only write from offset on 206 Partial Content; a 200 OK means the server
                            // returned the full file from byte 0 (ignoring Range), so truncate first.
                            val startPosition = if (response.code == 206) downloadedBytes else 0L
                            saveResponseToFile(response, outputFile, startPosition)
                            if (response.isSuccessful) {
                                return
                            }
                        } else {
                            attempt++
                            logcat(LogPriority.ERROR) { "Unexpected response code: ${response.code}. Retrying..." }
                            if (response.code == 416) {
                                // 416: Range Not Satisfiable
                                outputFile.delete()
                            }
                            failed = true
                        }
                    }
                } finally {
                    cancelHandle.dispose()
                }
                if (failed) exponentialBackoff(attempt - 1)
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                logcat(LogPriority.ERROR) { "Download interrupted: ${e.message}. Retrying..." }
                // Wait or handle as needed before retrying
                attempt++
                exponentialBackoff(attempt - 1)
            }
        }
        throw IOException("Max retry attempts reached.")
    }

    // Helper function to save data incrementally
    private suspend fun saveResponseToFile(response: Response, outputFile: File, startPosition: Long) {
        val body = response.body

        // Use RandomAccessFile to write from specific position
        RandomAccessFile(outputFile, "rw").use { file ->
            if (startPosition == 0L && file.length() > 0L) {
                file.setLength(0L)
            }
            file.seek(startPosition)
            body.byteStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    currentCoroutineContext().ensureActive()
                    file.write(buffer, 0, bytesRead)
                }
            }
        }
    }

    // Increment attempt and apply exponential backoff
    private suspend fun exponentialBackoff(attempt: Int) {
        val backoffDelay = calculateExponentialBackoff(attempt)
        delay(backoffDelay)
    }

    // Helper function to calculate exponential backoff with jitter
    private fun calculateExponentialBackoff(attempt: Int, baseDelay: Long = 1000L, maxDelay: Long = 32000L): Long {
        // Calculate the exponential delay
        val delay = baseDelay * 2.0.pow(attempt).toLong()
        logcat(LogPriority.ERROR) { "Exponential backoff delay: $delay ms" }
        // Apply jitter by adding a random value to avoid synchronized retries in distributed systems
        return (delay + Random.nextLong(0, 1000)).coerceAtMost(maxDelay)
    }
    // KMK <--

    /**
     * @deprecated Since extension-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default", ReplaceWith("client"))
    @Suppress("UNUSED")
    /* SY --> */
    open /* SY <-- */val cloudflareClient: OkHttpClient
        get() = client

    fun defaultUserAgentProvider() = preferences.defaultUserAgent.get().trim()

    companion object {
        // KMK -->
        private const val MAX_RETRY = 5

        /**
         * Adds the User-Agent interceptors in the order the shared client needs: [MangaDexUserAgentInterceptor]
         * first, because MangaDex challenges the default browser User-Agent and [UserAgentInterceptor] only fills
         * in a User-Agent that is still missing.
         */
        internal fun OkHttpClient.Builder.addUserAgentInterceptors(
            defaultUserAgentProvider: () -> String,
        ): OkHttpClient.Builder = this
            .addInterceptor(MangaDexUserAgentInterceptor())
            .addInterceptor(UserAgentInterceptor(defaultUserAgentProvider))
        // KMK <--
    }
}
