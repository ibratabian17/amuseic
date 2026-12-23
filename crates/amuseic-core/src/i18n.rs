use serde::Deserialize;
use std::collections::HashMap;
use std::sync::{Arc, OnceLock};
use thiserror::Error;

const EN_GB_JSON: &str = include_str!("../../../assets/locales/en-GB.json");

macro_rules! locale_table {
    ($(($code:expr, $label:expr, $file:expr)),* $(,)?) => {
        pub const AVAILABLE_LOCALES: &[(&str, &str)] = &[
            ("en-GB", "English (UK)"),
            $(($code, $label),)*
        ];

        fn bundled_locale_json(normalized: &str) -> Option<&'static str> {
            match normalized {
                "en-GB" => Some(EN_GB_JSON),
                $($code => Some(include_str!(concat!("../../../assets/locales/", $file))),)*
                _ => None,
            }
        }
    };
}

locale_table!(
    ("en-US", "English (US)", "en-US.json"),
    ("en-AU", "English (Australia)", "en-AU.json"),
    ("ar", "العربية", "ar.json"),
    ("ca", "Català", "ca.json"),
    ("cs", "Čeština", "cs.json"),
    ("da", "Dansk", "da.json"),
    ("de", "Deutsch", "de.json"),
    ("el", "Ελληνικά", "el.json"),
    ("es", "Español (Latinoamérica)", "es.json"),
    ("es-ES", "Español (España)", "es-ES.json"),
    ("fi", "Suomi", "fi.json"),
    ("fr", "Français", "fr.json"),
    ("fr-CA", "Français (Canada)", "fr-CA.json"),
    ("he", "עברית", "he.json"),
    ("hi", "हिन्दी", "hi.json"),
    ("hr", "Hrvatski", "hr.json"),
    ("hu", "Magyar", "hu.json"),
    ("id", "Bahasa Indonesia", "id.json"),
    ("it", "Italiano", "it.json"),
    ("ja", "日本語", "ja.json"),
    ("ko", "한국어", "ko.json"),
    ("ms", "Bahasa Melayu", "ms.json"),
    ("nb", "Norsk Bokmål", "nb.json"),
    ("nl", "Nederlands", "nl.json"),
    ("pl", "Polski", "pl.json"),
    ("pt-BR", "Português (Brasil)", "pt-BR.json"),
    ("pt-PT", "Português (Portugal)", "pt-PT.json"),
    ("ro", "Română", "ro.json"),
    ("ru", "Русский", "ru.json"),
    ("sk", "Slovenčina", "sk.json"),
    ("sl", "Slovenščina", "sl.json"),
    ("sv", "Svenska", "sv.json"),
    ("th", "ไทย", "th.json"),
    ("tr", "Türkçe", "tr.json"),
    ("uk", "Українська", "uk.json"),
    ("vi", "Tiếng Việt", "vi.json"),
    ("zh-Hans-CN", "简体中文", "zh-Hans-CN.json"),
    ("zh-Hant-HK", "繁體中文（香港）", "zh-Hant-HK.json"),
    ("zh-Hant-TW", "繁體中文（台灣）", "zh-Hant-TW.json"),
);

#[derive(Debug, Error)]
pub enum I18nError {
    #[error("failed to parse localization JSON: {0}")]
    Parse(#[from] serde_json::Error),
}

#[derive(Debug, Clone)]
pub struct I18nCatalog {
    strings: Arc<HashMap<String, String>>,
    fallback: Arc<HashMap<String, String>>,
    locale: String,
}

#[derive(Debug, Deserialize)]
#[serde(untagged)]
enum LocaleEntry {
    Plain(String),
    Structured {
        value: String,
        #[serde(default)]
        #[allow(dead_code)]
        description: Option<String>,
    },
}

fn parse_catalog_map(json: &str) -> Result<HashMap<String, String>, I18nError> {
    let raw: HashMap<String, LocaleEntry> = serde_json::from_str(json)?;
    Ok(raw
        .into_iter()
        .filter_map(|(k, entry)| {
            let v = match entry {
                LocaleEntry::Plain(s) => s,
                LocaleEntry::Structured { value, .. } => value,
            };
            if v.is_empty() { None } else { Some((k, v)) }
        })
        .collect())
}

fn en_gb_shared() -> Result<Arc<HashMap<String, String>>, I18nError> {
    static CACHE: OnceLock<Arc<HashMap<String, String>>> = OnceLock::new();
    if let Some(cached) = CACHE.get() {
        return Ok(Arc::clone(cached));
    }
    let parsed = Arc::new(parse_catalog_map(EN_GB_JSON)?);
    let _ = CACHE.set(Arc::clone(&parsed));
    Ok(parsed)
}

fn empty_fallback_shared() -> Arc<HashMap<String, String>> {
    static EMPTY: OnceLock<Arc<HashMap<String, String>>> = OnceLock::new();
    Arc::clone(EMPTY.get_or_init(|| Arc::new(HashMap::new())))
}

impl I18nCatalog {
    pub fn available_locales() -> &'static [(&'static str, &'static str)] {
        AVAILABLE_LOCALES
    }

    pub fn en_gb() -> Result<Self, I18nError> {
        let strings = en_gb_shared()?;
        Ok(Self {
            strings,
            fallback: empty_fallback_shared(),
            locale: "en-GB".to_owned(),
        })
    }

    pub fn for_locale(locale: &str) -> Result<Self, I18nError> {
        let normalized = normalize_locale_code(locale);
        let fallback = en_gb_shared()?;
        if normalized == "en-GB" {
            return Ok(Self {
                strings: fallback,
                fallback: empty_fallback_shared(),
                locale: "en-GB".to_owned(),
            });
        }
        let json = bundled_locale_json(normalized).unwrap_or(EN_GB_JSON);
        let strings = Arc::new(parse_catalog_map(json)?);
        Ok(Self {
            strings,
            fallback,
            locale: normalized.to_owned(),
        })
    }

    pub fn from_json(json: &str) -> Result<Self, I18nError> {
        let strings = Arc::new(parse_catalog_map(json)?);
        Ok(Self {
            strings,
            fallback: empty_fallback_shared(),
            locale: "custom".to_owned(),
        })
    }

    pub fn locale(&self) -> &str {
        &self.locale
    }

    pub fn len(&self) -> usize {
        self.strings.len()
    }

    pub fn is_empty(&self) -> bool {
        self.strings.is_empty()
    }

    pub fn t(&self, key: &str, vars: &[(&str, &str)]) -> String {
        let raw = self
            .strings
            .get(key)
            .or_else(|| self.fallback.get(key))
            .map(String::as_str)
            .unwrap_or(key);
        interpolate(raw, vars)
    }

    pub fn plural(&self, base_key: &str, count: usize, vars: &[(&str, &str)]) -> String {
        let suffix = match count {
            1 => "one",
            2 => {
                let two_key = format!("{base_key}.two");
                if self.strings.contains_key(&two_key) || self.fallback.contains_key(&two_key) {
                    "two"
                } else {
                    "other"
                }
            }
            _ => "other",
        };
        let full_key = format!("{base_key}.{suffix}");
        let raw = self
            .strings
            .get(&full_key)
            .or_else(|| self.strings.get(base_key))
            .or_else(|| self.fallback.get(&full_key))
            .or_else(|| self.fallback.get(base_key))
            .map(String::as_str)
            .unwrap_or(&full_key);

        let count_str = count.to_string();
        let mut all_vars = Vec::with_capacity(vars.len() + 2);
        all_vars.push(("count", count_str.as_str()));
        all_vars.push(("num", count_str.as_str()));
        all_vars.extend_from_slice(vars);
        interpolate(raw, &all_vars)
    }
}

fn normalize_locale_code(locale: &str) -> &'static str {
    let lower = locale.trim().to_ascii_lowercase().replace('_', "-");
    if lower == "en-us" {
        "en-US"
    } else if lower == "en-au" {
        "en-AU"
    } else if lower.starts_with("en") {
        "en-GB"
    } else if lower == "ar" || lower.starts_with("ar-") {
        "ar"
    } else if lower == "ca" || lower.starts_with("ca-") {
        "ca"
    } else if lower == "cs" || lower.starts_with("cs-") {
        "cs"
    } else if lower == "da" || lower.starts_with("da-") {
        "da"
    } else if lower == "de" || lower.starts_with("de-") {
        "de"
    } else if lower == "el" || lower.starts_with("el-") {
        "el"
    } else if lower == "es-es" {
        "es-ES"
    } else if lower == "es" || lower.starts_with("es-") {
        "es"
    } else if lower == "fi" || lower.starts_with("fi-") {
        "fi"
    } else if lower == "fr-ca" {
        "fr-CA"
    } else if lower == "fr" || lower.starts_with("fr-") {
        "fr"
    } else if lower == "he" || lower.starts_with("he-") || lower == "iw" || lower.starts_with("iw-")
    {
        "he"
    } else if lower == "hi" || lower.starts_with("hi-") {
        "hi"
    } else if lower == "hr" || lower.starts_with("hr-") {
        "hr"
    } else if lower == "hu" || lower.starts_with("hu-") {
        "hu"
    } else if lower == "id" || lower.starts_with("id-") || lower == "in" || lower.starts_with("in-")
    {
        "id"
    } else if lower == "it" || lower.starts_with("it-") {
        "it"
    } else if lower == "ja" || lower.starts_with("ja-") || lower == "jp" {
        "ja"
    } else if lower == "ko" || lower.starts_with("ko-") {
        "ko"
    } else if lower == "ms" || lower.starts_with("ms-") {
        "ms"
    } else if lower == "nb" || lower.starts_with("nb-") || lower == "no" {
        "nb"
    } else if lower == "nl" || lower.starts_with("nl-") {
        "nl"
    } else if lower == "pl" || lower.starts_with("pl-") {
        "pl"
    } else if lower == "pt-br" {
        "pt-BR"
    } else if lower == "pt" || lower.starts_with("pt-") {
        "pt-PT"
    } else if lower == "ro" || lower.starts_with("ro-") {
        "ro"
    } else if lower == "ru" || lower.starts_with("ru-") {
        "ru"
    } else if lower == "sk" || lower.starts_with("sk-") {
        "sk"
    } else if lower == "sl" || lower.starts_with("sl-") {
        "sl"
    } else if lower == "sv" || lower.starts_with("sv-") {
        "sv"
    } else if lower == "th" || lower.starts_with("th-") {
        "th"
    } else if lower == "tr" || lower.starts_with("tr-") {
        "tr"
    } else if lower == "uk" || lower.starts_with("uk-") {
        "uk"
    } else if lower == "vi" || lower.starts_with("vi-") {
        "vi"
    } else if matches!(
        lower.as_str(),
        "zh-hant-hk" | "zh-hk" | "zh-hant-mo" | "zh-mo"
    ) {
        "zh-Hant-HK"
    } else if lower == "zh-tw" || lower.starts_with("zh-hant") {
        "zh-Hant-TW"
    } else if lower.starts_with("zh") {
        "zh-Hans-CN"
    } else {
        "en-GB"
    }
}

fn interpolate(template: &str, vars: &[(&str, &str)]) -> String {
    let mut out = template.to_owned();
    for (k, v) in vars {
        let token = format!("@@{k}@@");
        if out.contains(&token) {
            out = out.replace(&token, v);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn interpolates_placeholders_and_plurals() {
        let cat = I18nCatalog::en_gb().unwrap();
        assert_eq!(
            cat.t("Amuseic.Detail.UpdatedDate", &[("date", "Today")]),
            "Updated Today"
        );
        assert_eq!(cat.plural("Amuseic.Detail.Duration.Song", 1, &[]), "1 song");
        assert_eq!(
            cat.plural("Amuseic.Detail.Duration.Song", 12, &[]),
            "12 songs"
        );
        assert_eq!(
            cat.plural("ASE.Web.Music.Social.Friends.Listening", 1, &[]),
            "1 Friend Listening"
        );
        assert_eq!(
            cat.plural("ASE.Web.Music.Social.Friends.Listening", 3, &[]),
            "3 Friends Listening"
        );
    }

    fn resolved(locale: &str) -> String {
        I18nCatalog::for_locale(locale).unwrap().locale().to_owned()
    }

    #[test]
    fn every_available_locale_resolves_to_itself() {
        let locales = I18nCatalog::available_locales();
        assert!(locales.iter().any(|(code, _)| *code == "en-GB"));
        for (code, _) in locales {
            assert_eq!(resolved(code), *code);
        }
    }

    #[test]
    fn regional_and_legacy_codes_resolve_to_a_bundled_locale() {
        for (requested, expected) in [
            ("en-CA", "en-GB"),
            ("ar-SA", "ar"),
            ("ca-ES", "ca"),
            ("cs-CZ", "cs"),
            ("da-DK", "da"),
            ("de-AT", "de"),
            ("el-GR", "el"),
            ("es-MX", "es"),
            ("fi-FI", "fi"),
            ("fr-FR", "fr"),
            ("he-IL", "he"),
            ("iw", "he"),
            ("iw-IL", "he"),
            ("hi-IN", "hi"),
            ("hr-HR", "hr"),
            ("hu-HU", "hu"),
            ("id-ID", "id"),
            ("in", "id"),
            ("in-ID", "id"),
            ("it-CH", "it"),
            ("ja-JP", "ja"),
            ("jp", "ja"),
            ("ko-KR", "ko"),
            ("ms-MY", "ms"),
            ("nb-NO", "nb"),
            ("no", "nb"),
            ("nl-BE", "nl"),
            ("pl_PL", "pl"),
            ("pt", "pt-PT"),
            ("pt-AO", "pt-PT"),
            ("ro-RO", "ro"),
            ("ru-RU", "ru"),
            ("sk-SK", "sk"),
            ("sl-SI", "sl"),
            ("sv-SE", "sv"),
            ("th-TH", "th"),
            ("tr-TR", "tr"),
            ("uk-UA", "uk"),
            ("vi-VN", "vi"),
            ("zh", "zh-Hans-CN"),
            ("zh-SG", "zh-Hans-CN"),
            ("xx", "en-GB"),
        ] {
            assert_eq!(resolved(requested), expected, "{requested}");
        }
    }

    #[test]
    fn traditional_chinese_never_resolves_to_simplified() {
        for (requested, expected) in [
            ("zh-HK", "zh-Hant-HK"),
            ("zh-MO", "zh-Hant-HK"),
            ("zh-Hant-MO", "zh-Hant-HK"),
            ("zh-TW", "zh-Hant-TW"),
            ("zh-Hant", "zh-Hant-TW"),
            ("zh-Hant-US", "zh-Hant-TW"),
        ] {
            assert_eq!(resolved(requested), expected, "{requested}");
        }
    }

    #[test]
    fn two_items_use_the_dual_form_when_a_locale_has_one() {
        let cat = I18nCatalog::from_json(
            r#"{
                "Song.one": {"value": "@@count@@ skladba"},
                "Song.two": {"value": "@@count@@ skladbi"},
                "Song.other": {"value": "@@count@@ skladb"},
                "Album.other": {"value": "@@count@@ albumov"}
            }"#,
        )
        .unwrap();
        assert_eq!(cat.plural("Song", 2, &[]), "2 skladbi");
        assert_eq!(cat.plural("Song", 5, &[]), "5 skladb");
        assert_eq!(cat.plural("Album", 2, &[]), "2 albumov");
    }
}
