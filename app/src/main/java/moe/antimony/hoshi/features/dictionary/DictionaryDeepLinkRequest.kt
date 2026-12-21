package moe.antimony.hoshi.features.dictionary

import android.content.Intent
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal const val OpenDictionaryLookupAction = "moe.antimony.hoshi.action.OPEN_DICTIONARY_LOOKUP"
internal const val OpenDictionaryLookupTextExtra = "moe.antimony.hoshi.extra.DICTIONARY_LOOKUP_TEXT"
internal const val OpenDictionaryLookupProfileExtra = "moe.antimony.hoshi.extra.DICTIONARY_LOOKUP_PROFILE"

internal enum class DictionaryDeepLinkDestination {
    Overlay,
    MainApp,
}

internal data class DictionaryDeepLinkRequest(
    val text: String,
    val destination: DictionaryDeepLinkDestination,
    val profileId: String? = null,
) {
    fun toUrl(): String {
        val parameters = buildList {
            if (text.isNotBlank()) {
                add("$TextParameter=${encode(text)}")
                if (destination == DictionaryDeepLinkDestination.MainApp) add("$ModeParameter=$AppMode")
            }
            if (!profileId.isNullOrBlank()) add("$ProfileParameter=${encode(profileId)}")
        }
        return if (parameters.isEmpty()) BaseUrl else parameters.joinToString("&", prefix = "$BaseUrl?")
    }

    companion object {
        private const val Scheme = "hoshi"
        private const val Host = "search"
        private const val BaseUrl = "$Scheme://$Host"
        private const val AppMode = "app"
        const val TextParameter = "text"
        const val ModeParameter = "mode"
        const val ProfileParameter = "profile"

        fun from(action: String?, uri: String?): DictionaryDeepLinkRequest? {
            if (action != Intent.ACTION_VIEW || uri == null) return null

            return runCatching {
                val parsedUri = URI(uri)
                if (parsedUri.scheme != Scheme || parsedUri.host != Host) return null

                val queryParameters = parsedUri.rawQuery
                    ?.split('&')
                    .orEmpty()
                    .map { parameter ->
                        val parts = parameter.split('=', limit = 2)
                        decode(parts[0]) to decode(parts.getOrElse(1) { "" })
                    }
                val text = queryParameters.firstOrNull { it.first == TextParameter }?.second.orEmpty()
                val mode = queryParameters.firstOrNull { it.first == ModeParameter }?.second
                DictionaryDeepLinkRequest(
                    text = text,
                    profileId = queryParameters.firstOrNull { it.first == ProfileParameter }?.second?.takeIf { it.isNotBlank() },
                    destination = if (mode == AppMode || text.isBlank()) {
                        DictionaryDeepLinkDestination.MainApp
                    } else {
                        DictionaryDeepLinkDestination.Overlay
                    },
                )
            }.getOrNull()
        }

        fun fromIntent(intent: Intent?): DictionaryDeepLinkRequest? =
            from(
                action = intent?.action,
                uri = intent?.dataString,
            )

        // Spaces use %20 in both directions so literal + signs survive, e.g. C++.
        private fun encode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

        private fun decode(value: String): String =
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }
}

data class PendingDictionaryLookupRequest(
    val query: String,
    val requestId: Long,
    val profileId: String? = null,
) {
    companion object {
        fun from(
            action: String?,
            query: String?,
            requestId: Long,
            profileId: String? = null,
        ): PendingDictionaryLookupRequest? =
            if (action == OpenDictionaryLookupAction) {
                PendingDictionaryLookupRequest(
                    query = query.orEmpty(),
                    requestId = requestId,
                    profileId = profileId?.takeIf { it.isNotBlank() },
                )
            } else {
                null
            }

        fun fromIntent(intent: Intent?, requestId: Long): PendingDictionaryLookupRequest? =
            from(
                action = intent?.action,
                query = intent?.getStringExtra(OpenDictionaryLookupTextExtra),
                profileId = intent?.getStringExtra(OpenDictionaryLookupProfileExtra),
                requestId = requestId,
            )
    }
}
