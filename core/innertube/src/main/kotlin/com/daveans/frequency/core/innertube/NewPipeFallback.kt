package com.daveans.frequency.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * The last fallback: NewPipe Extractor (GPL-3.0, https://github.com/TeamNewPipe/NewPipeExtractor),
 * which decodes signatures and handles YouTube's web player itself. Initialised only when first
 * needed, so it costs no memory while the faster clients work.
 */
class NewPipeFallback(private val http: OkHttpClient) : FallbackStreamSource {

    @Volatile
    private var initialised = false

    override suspend fun audioFormats(videoId: String): List<AudioFormat> = withContext(Dispatchers.IO) {
        ensureInit()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        info.audioStreams.filter { it.isUrl }.map { stream ->
            AudioFormat(
                itag = stream.itag,
                url = stream.content,
                signatureCipher = null,
                mimeType = stream.format?.mimeType ?: "audio/unknown",
                bitrate = if (stream.bitrate > 0) stream.bitrate else stream.averageBitrate * 1000,
                contentLength = stream.itagItem?.contentLength?.takeIf { it > 0 },
            )
        }
    }

    private fun ensureInit() {
        if (initialised) return
        synchronized(this) {
            if (!initialised) {
                NewPipe.init(OkHttpDownloader(http))
                initialised = true
            }
        }
    }

    private class OkHttpDownloader(private val http: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), body)
                .header("User-Agent", USER_AGENT)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            http.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                return Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body?.string(),
                    response.request.url.toString(),
                )
            }
        }

        companion object {
            private const val USER_AGENT =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
        }
    }
}
