pub fn is_devanagari_char(c: char) -> bool {
    (0x0900..=0x097F).contains(&(c as u32))
}

fn deva_indep_vowel(c: char) -> Option<&'static str> {
    match c {
        'ऄ' | 'ऎ' | 'ए' | 'ऍ' => Some("e"),
        'अ' => Some("a"),
        'आ' => Some("aa"),
        'इ' => Some("i"),
        'ई' => Some("ee"),
        'उ' => Some("u"),
        'ऊ' => Some("oo"),
        'ऋ' => Some("ri"),
        'ऌ' => Some("li"),
        'ऐ' => Some("ai"),
        'ऑ' | 'ऒ' | 'ओ' => Some("o"),
        'औ' => Some("au"),
        _ => None,
    }
}

fn deva_dep_vowel(c: char) -> Option<&'static str> {
    match c {
        'ा' => Some("aa"),
        'ि' => Some("i"),
        'ी' => Some("ee"),
        'ु' => Some("u"),
        'ू' => Some("oo"),
        'ृ' => Some("ri"),
        'ॄ' => Some("ree"),
        'ॅ' | 'ॆ' | 'े' => Some("e"),
        'ै' => Some("ai"),
        'ॉ' | 'ॊ' | 'ो' => Some("o"),
        'ौ' => Some("au"),
        'ॢ' => Some("li"),
        'ॣ' => Some("lee"),
        _ => None,
    }
}

fn deva_consonant(c: char) -> Option<&'static str> {
    match c {
        'क' => Some("k"),
        'ख' => Some("kh"),
        'ग' => Some("g"),
        'घ' => Some("gh"),
        'ङ' => Some("ng"),
        'च' => Some("ch"),
        'छ' => Some("chh"),
        'ज' => Some("j"),
        'झ' => Some("jh"),
        'ञ' => Some("ny"),
        'ट' => Some("t"),
        'ठ' => Some("th"),
        'ड' => Some("d"),
        'ढ' => Some("dh"),
        'ण' => Some("n"),
        'त' => Some("t"),
        'थ' => Some("th"),
        'द' => Some("d"),
        'ध' => Some("dh"),
        'न' | 'ऩ' => Some("n"),
        'प' => Some("p"),
        'फ' => Some("ph"),
        'ब' => Some("b"),
        'भ' => Some("bh"),
        'म' => Some("m"),
        'य' | 'य़' => Some("y"),
        'र' | 'ऱ' => Some("r"),
        'ल' | 'ळ' | 'ऴ' => Some("l"),
        'व' => Some("v"),
        'श' | 'ष' => Some("sh"),
        'स' => Some("s"),
        'ह' => Some("h"),
        '\u{0958}' => Some("q"),
        '\u{0959}' => Some("kh"),
        '\u{095A}' => Some("gh"),
        '\u{095B}' => Some("z"),
        '\u{095C}' => Some("r"),
        '\u{095D}' => Some("rh"),
        '\u{095E}' => Some("f"),
        _ => None,
    }
}

pub fn romanize_devanagari_word(chars: &[char]) -> String {
    let len = chars.len();
    let mut res = String::with_capacity(len * 2);
    let mut i = 0usize;
    while i < len {
        let c = chars[i];
        if let Some(v) = deva_indep_vowel(c) {
            res.push_str(v);
            i += 1;
            continue;
        }
        if let Some(v) = deva_dep_vowel(c) {
            res.push_str(v);
            i += 1;
            continue;
        }
        if c == '\u{0902}' || c == '\u{0901}' {
            res.push('n');
            i += 1;
            continue;
        }
        if c == '\u{0903}' {
            res.push('h');
            i += 1;
            continue;
        }
        if let Some(mut base) = deva_consonant(c) {
            let mut j = i + 1;
            if j < len && chars[j] == '\u{093C}' {
                base = match c {
                    'क' => "q",
                    'ख' => "kh",
                    'ग' => "gh",
                    'ज' => "z",
                    'ड' => "r",
                    'ढ' => "rh",
                    'फ' => "f",
                    _ => base,
                };
                j += 1;
            }
            if c == 'ज' && j + 1 < len && chars[j] == '\u{094D}' && chars[j + 1] == 'ञ' {
                base = "gy";
                j += 2;
            } else if j < len && chars[j] == '\u{094D}' {
                res.push_str(base);
                i = j + 1;
                continue;
            }

            let mut matra = "";
            if j < len
                && let Some(m) = deva_dep_vowel(chars[j])
            {
                matra = m;
                j += 1;
            }
            let mut nasal = "";
            if j < len && (chars[j] == '\u{0902}' || chars[j] == '\u{0901}') {
                nasal = "n";
                j += 1;
            } else if j < len && chars[j] == '\u{0903}' {
                nasal = "h";
                j += 1;
            }

            if !matra.is_empty() {
                res.push_str(base);
                res.push_str(matra);
                res.push_str(nasal);
            } else {
                let is_word_final = j >= len;
                let mut drop_schwa = is_word_final;
                if !is_word_final && i > 0 {
                    let mut k = j;
                    if deva_consonant(chars[k]).is_some() {
                        k += 1;
                        if k < len && chars[k] == '\u{093C}' {
                            k += 1;
                        }
                        if k < len && deva_dep_vowel(chars[k]).is_some() {
                            drop_schwa = true;
                        }
                    }
                }
                res.push_str(base);
                if !drop_schwa {
                    res.push('a');
                }
                res.push_str(nasal);
            }
            i = j;
            continue;
        }
        res.push(c);
        i += 1;
    }
    res
}
