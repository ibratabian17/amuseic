package com.amuseic.app.ui.screens

internal val Storefronts = listOf(
    "us" to "United States",
    "id" to "Indonesia",
    "gb" to "United Kingdom",
    "jp" to "Japan",
    "kr" to "South Korea",
    "au" to "Australia",
    "ca" to "Canada",
    "de" to "Germany",
    "fr" to "France",
    "es" to "Spain",
    "it" to "Italy",
    "nl" to "Netherlands",
    "se" to "Sweden",
    "br" to "Brazil",
    "mx" to "Mexico",
    "in" to "India",
    "sg" to "Singapore",
    "my" to "Malaysia",
    "ph" to "Philippines",
    "th" to "Thailand",
    "tw" to "Taiwan",
    "hk" to "Hong Kong",
    "nz" to "New Zealand",
)

internal val AppLanguages = listOf(
    "auto" to "System Default",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "id" to "Bahasa Indonesia",
    "ja" to "日本語",
    "ko" to "한국어",
    "zh-CN" to "简体中文",
    "zh-TW" to "繁體中文",
    "es" to "Español",
    "fr" to "Français",
    "de" to "Deutsch",
    "pt-BR" to "Português (Brasil)",
    "ru" to "Русский",
    "ar" to "العربية",
    "hi" to "हिन्दी",
    "th" to "ไทย",
    "vi" to "Tiếng Việt",
    "tr" to "Türkçe",
    "it" to "Italiano",
    "nl" to "Nederlands",
    "pl" to "Polski",
    "uk" to "Українська",
    "ms" to "Bahasa Melayu",
)

internal val StartupRoutes = listOf(
    "/home" to "Home",
    "/library/recently-added" to "Recently Added",
    "/library/songs" to "Songs",
    "/library/albums" to "Albums",
    "/library/artist/all" to "Artists",
    "/new" to "New",
    "/radio" to "Radio",
    "/search" to "Search",
)

internal val LibrarySectionItems = listOf(
    "recently_added" to "Recently Added",
    "artists" to "Artists",
    "albums" to "Albums",
    "songs" to "Songs",
    "downloaded" to "Downloaded",
    "music_videos" to "Music Videos",
    "made_for_you" to "Made For You",
    "composers" to "Composers",
    "genres" to "Genres",
    "compilations" to "Compilations",
    "tv_and_movies" to "TV & Movies",
)

internal val MoviesRatings = listOf(
    "allow_all" to "Allow All",
    "pg13" to "PG-13",
    "pg" to "PG",
    "g" to "G",
    "dont_allow" to "Don't Allow",
)

internal val TvRatings = listOf(
    "allow_all" to "Allow All",
    "tv14" to "TV-14",
    "tvpg" to "TV-PG",
    "tvg" to "TV-G",
    "dont_allow" to "Don't Allow",
)

internal val CastTvPresets = listOf(
    "1080p60" to "1080p · 60 fps",
    "1080p30" to "1080p · 30 fps",
    "720p60" to "720p · 60 fps",
    "720p30" to "720p · 30 fps",
)

internal val StreamingLosslessQualities = listOf(
    "lossless" to "Lossless (up to 24-bit/48 kHz)",
    "hires_lossless" to "Hi-Res Lossless (up to 24-bit/192 kHz)",
)

internal val DownloadQualities = listOf(
    "aac" to "Standard (AAC)",
    "aac_high" to "High Quality (AAC)",
    "alac_lossless" to "Lossless (ALAC)",
    "alac_hires" to "Hi-Res Lossless (ALAC)",
)

internal val LyricsProviders = listOf(
    "kpoe" to "Lyrics+ (KPoe)",
    "customKpoe" to "Custom KPoe",
    "lrcred" to "lrc.red",
    "unison" to "Unison",
    "lrclib" to "LRCLIB",
)

internal val KpoeSources = listOf(
    "lyricsplus" to "Lyrics+",
    "qq" to "QQ Music",
)

internal val TranslationProviders = listOf(
    "google" to "Google Translate",
    "gemini" to "Gemini",
    "openrouter" to "OpenRouter",
    "deepl" to "DeepL",
    "deepl-keyless" to "DeepL (Keyless)",
)

internal val RomanizationProviders = listOf(
    "offline" to "Offline",
    "google" to "Google",
    "gemini" to "Gemini",
    "openrouter" to "OpenRouter",
)

internal val TargetLanguages = listOf(
    "" to "Auto",
    "en" to "English",
    "id" to "Indonesian",
    "ja" to "Japanese",
    "ko" to "Korean",
    "zh-CN" to "Chinese (Simplified)",
    "zh-TW" to "Chinese (Traditional)",
    "es" to "Spanish",
    "fr" to "French",
    "de" to "German",
    "pt-BR" to "Portuguese (Brazil)",
    "ru" to "Russian",
    "ar" to "Arabic",
    "hi" to "Hindi",
    "th" to "Thai",
    "vi" to "Vietnamese",
    "tr" to "Turkish",
    "it" to "Italian",
    "nl" to "Dutch",
    "pl" to "Polish",
    "uk" to "Ukrainian",
    "ms" to "Malay",
)

internal val TransliterationScripts = listOf(
    "latin" to "Latin",
    "japanese" to "Japanese",
    "korean" to "Korean",
    "cyrillic" to "Cyrillic",
    "devanagari" to "Devanagari",
    "arabic" to "Arabic",
    "hebrew" to "Hebrew",
    "greek" to "Greek",
    "thai" to "Thai",
)

internal val GeminiModels = listOf(
    "gemini-flash-latest" to "gemini-flash-latest",
    "gemini-flash-lite-latest" to "gemini-flash-lite-latest",
    "gemini-3.1-pro-preview" to "gemini-3.1-pro-preview",
    "gemini-3.1-flash-lite" to "gemini-3.1-flash-lite",
    "gemini-3-flash-preview" to "gemini-3-flash-preview",
    "gemini-2.5-flash" to "gemini-2.5-flash",
    "gemini-2.5-pro" to "gemini-2.5-pro",
    "gemini-2.5-flash-lite" to "gemini-2.5-flash-lite",
    "gemini-2.0-flash" to "gemini-2.0-flash",
    "gemini-2.0-flash-lite" to "gemini-2.0-flash-lite",
    "gemma-4-31b-it" to "gemma-4-31b-it",
    "gemma-4-26b-a4b-it" to "gemma-4-26b-a4b-it",
)

internal val GeminiRomanizationModels = listOf(
    "gemini-flash-latest" to "gemini-flash-latest",
    "gemini-flash-lite-latest" to "gemini-flash-lite-latest",
    "gemini-3-pro-preview" to "gemini-3-pro-preview",
    "gemini-3-flash-preview" to "gemini-3-flash-preview",
    "gemini-2.5-flash" to "gemini-2.5-flash",
    "gemini-2.5-pro" to "gemini-2.5-pro",
    "gemini-2.5-flash-lite" to "gemini-2.5-flash-lite",
    "gemini-2.0-flash" to "gemini-2.0-flash",
    "gemini-2.0-flash-lite" to "gemini-2.0-flash-lite",
    "gemma-4-31b-it" to "gemma-4-31b-it",
    "gemma-4-26b-a4b-it" to "gemma-4-26b-a4b-it",
)

internal val SongCacheLimits = listOf(
    256L to "256 MB",
    512L to "512 MB",
    1024L to "1 GB",
    2048L to "2 GB",
    5120L to "5 GB",
)

internal fun storefrontLabel(code: String): String {
    if (code.isBlank()) return "Automatic"
    val name = Storefronts.firstOrNull { it.first.equals(code, ignoreCase = true) }?.second
    return if (name != null) "$name (${code.uppercase()})" else code.uppercase()
}

internal fun audioQualityLabel(quality: String): String = when (quality) {
    "hires_lossless" -> "Hi-Res Lossless"
    "lossless" -> "Lossless"
    "atmos" -> "Dolby Atmos"
    else -> "High Quality (AAC)"
}

internal fun lookupLabel(options: List<Pair<String, String>>, key: String, fallback: String = key): String =
    options.firstOrNull { it.first == key }?.second ?: fallback


