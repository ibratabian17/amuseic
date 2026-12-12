use std::collections::{BTreeMap, BTreeSet};

#[derive(Debug, Clone)]
pub struct AmpQuery {
    params: BTreeMap<String, String>,
    sets: BTreeMap<String, BTreeSet<String>>,
}

impl Default for AmpQuery {
    fn default() -> Self {
        Self::new("en-GB")
    }
}

impl AmpQuery {
    pub fn new(language_tag: &str) -> Self {
        let mut params = BTreeMap::new();
        params.insert("l".into(), language_tag.to_owned());
        params.insert("platform".into(), "web".into());
        params.insert("format[resources]".into(), "map".into());

        let mut sets = BTreeMap::new();
        let mut art = BTreeSet::new();
        art.insert("f".into());
        sets.insert("art[url]".into(), art);

        Self { params, sets }
    }

    pub fn without_format_map(mut self) -> Self {
        self.params.remove("format[resources]");
        self
    }

    pub fn without_language(mut self) -> Self {
        self.params.remove("l");
        self
    }

    pub fn language(&self) -> Option<&str> {
        self.params.get("l").map(String::as_str)
    }

    pub fn without_platform(mut self) -> Self {
        self.params.remove("platform");
        self
    }

    pub fn without_art_url(mut self) -> Self {
        self.sets.remove("art[url]");
        self.params.remove("art[url]");
        self
    }

    pub fn with_timezone(mut self, tz_offset: impl Into<String>) -> Self {
        self.params.insert("timezone".into(), tz_offset.into());
        self
    }

    pub fn param(mut self, key: impl Into<String>, value: impl Into<String>) -> Self {
        self.params.insert(key.into(), value.into());
        self
    }

    pub fn add_to_set(mut self, key: impl Into<String>, values: &[&str]) -> Self {
        let entry = self.sets.entry(key.into()).or_default();
        for v in values {
            entry.insert((*v).to_owned());
        }
        self
    }

    pub fn set_art_url(mut self, values: &[&str]) -> Self {
        let mut set = BTreeSet::new();
        for v in values {
            set.insert((*v).to_owned());
        }
        self.sets.insert("art[url]".into(), set);
        self
    }

    pub fn encode(&self) -> String {
        let mut combined: BTreeMap<&str, std::borrow::Cow<'_, str>> = self
            .params
            .iter()
            .map(|(k, v)| (k.as_str(), std::borrow::Cow::Borrowed(v.as_str())))
            .collect();
        for (k, v) in &self.sets {
            if !v.is_empty() {
                let cap = v.iter().map(|s| s.len() + 1).sum::<usize>();
                let mut joined = String::with_capacity(cap);
                for (i, item) in v.iter().enumerate() {
                    if i > 0 {
                        joined.push(',');
                    }
                    joined.push_str(item);
                }
                combined.insert(k.as_str(), std::borrow::Cow::Owned(joined));
            }
        }

        let est_cap: usize = combined.iter().map(|(k, v)| k.len() + v.len() + 2).sum();
        let mut out = String::with_capacity(est_cap);
        for (idx, (k, v)) in combined.iter().enumerate() {
            if idx > 0 {
                out.push('&');
            }
            push_uri_component(&mut out, k);
            out.push('=');
            push_uri_component(&mut out, v);
        }
        out
    }
}

fn push_uri_component(out: &mut String, input: &str) {
    const HEX: &[u8; 16] = b"0123456789ABCDEF";
    for &b in input.as_bytes() {
        let is_unreserved = b.is_ascii_alphanumeric()
            || matches!(
                b,
                b'-' | b'_' | b'.' | b'!' | b'~' | b'*' | b'\'' | b'(' | b')'
            );
        if is_unreserved {
            out.push(b as char);
        } else {
            out.push('%');
            out.push(HEX[(b >> 4) as usize] as char);
            out.push(HEX[(b & 0x0F) as usize] as char);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encodes_alphabetically_with_sorted_sets_and_percent20_spaces() {
        let q = AmpQuery::new("en-GB")
            .param("term", "daft punk")
            .add_to_set("with", &["serverBubbles", "lyrics"])
            .set_art_url(&["f", "c"]);
        let encoded = q.encode();
        assert_eq!(
            encoded,
            "art%5Burl%5D=c%2Cf&format%5Bresources%5D=map&l=en-GB&platform=web&term=daft%20punk&with=lyrics%2CserverBubbles"
        );
    }

    #[test]
    fn supports_xo_omission_flags() {
        let q = AmpQuery::new("en-GB")
            .without_format_map()
            .without_language()
            .without_platform()
            .without_art_url()
            .with_timezone("+07:00");
        assert_eq!(q.encode(), "timezone=%2B07%3A00");
    }
}
