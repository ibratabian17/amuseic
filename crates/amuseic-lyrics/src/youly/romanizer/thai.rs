pub fn is_thai_char(c: char) -> bool {
    (0x0E00..=0x0E7F).contains(&(c as u32))
}

fn thai_initial(c: char) -> Option<&'static str> {
    match c {
        'ก' => Some("k"),
        'ข' | 'ฃ' | 'ค' | 'ฅ' | 'ฆ' => Some("kh"),
        'ง' => Some("ng"),
        'จ' | 'ฉ' | 'ช' | 'ฌ' => Some("ch"),
        'ซ' | 'ศ' | 'ษ' | 'ส' => Some("s"),
        'ญ' | 'ย' => Some("y"),
        'ฎ' | 'ด' => Some("d"),
        'ฏ' | 'ต' => Some("t"),
        'ฐ' | 'ฑ' | 'ฒ' | 'ถ' | 'ท' | 'ธ' => Some("th"),
        'ณ' | 'น' => Some("n"),
        'บ' => Some("b"),
        'ป' => Some("p"),
        'ผ' | 'พ' | 'ภ' => Some("ph"),
        'ฝ' | 'ฟ' => Some("f"),
        'ม' => Some("m"),
        'ร' => Some("r"),
        'ล' | 'ฬ' => Some("l"),
        'ว' => Some("w"),
        'ห' | 'ฮ' => Some("h"),
        'อ' => Some(""),
        'ฤ' => Some("rue"),
        'ฦ' => Some("lue"),
        _ => None,
    }
}

fn thai_final(c: char) -> Option<&'static str> {
    match c {
        'ก' | 'ข' | 'ค' | 'ฆ' => Some("k"),
        'ง' => Some("ng"),
        'จ' | 'ฉ' | 'ช' | 'ซ' | 'ฌ' | 'ฎ' | 'ฏ' | 'ฐ' | 'ฑ' | 'ฒ' | 'ด' | 'ต' | 'ถ' | 'ท' | 'ธ'
        | 'ศ' | 'ษ' | 'ส' => Some("t"),
        'ญ' | 'ณ' | 'น' | 'ร' | 'ล' | 'ฬ' => Some("n"),
        'บ' | 'ป' | 'ผ' | 'ฝ' | 'พ' | 'ฟ' | 'ภ' => Some("p"),
        'ม' => Some("m"),
        _ => None,
    }
}

fn thai_cluster(a: char, b: char) -> Option<&'static str> {
    match (a, b) {
        ('ก', 'ร') => Some("kr"),
        ('ก', 'ล') => Some("kl"),
        ('ก', 'ว') => Some("kw"),
        ('ข', 'ร') | ('ค', 'ร') => Some("khr"),
        ('ข', 'ล') | ('ค', 'ล') => Some("khl"),
        ('ข', 'ว') | ('ค', 'ว') => Some("khw"),
        ('ต', 'ร') => Some("tr"),
        ('ป', 'ร') => Some("pr"),
        ('ป', 'ล') => Some("pl"),
        ('ผ', 'ล') | ('พ', 'ล') => Some("phl"),
        ('พ', 'ร') => Some("phr"),
        ('บ', 'ร') => Some("br"),
        ('บ', 'ล') => Some("bl"),
        ('ฟ', 'ร') => Some("fr"),
        ('ฟ', 'ล') => Some("fl"),
        ('ด', 'ร') => Some("dr"),
        _ => None,
    }
}

fn thai_is_followed_by_vowel(chars: &[char], idx: usize) -> bool {
    chars.get(idx + 1).is_some_and(|&nc| {
        matches!(
            nc,
            'ะ' | 'ั' | 'า' | 'ำ' | 'ิ' | 'ี' | 'ึ' | 'ื' | 'ุ' | 'ู' | '็' | '์'
        ) || ('\u{0E48}'..='\u{0E4B}').contains(&nc)
    })
}

fn thai_word_dict(s: &str) -> Option<&'static str> {
    match s {
        "ฉัน" => Some("chan"),
        "เธอ" => Some("thoe"),
        "คุณ" => Some("khun"),
        "ผม" => Some("phom"),
        "เรา" => Some("rao"),
        "เขา" => Some("khao"),
        "รัก" => Some("rak"),
        "คิดถึง" => Some("khitthueng"),
        "ใจ" => Some("chai"),
        "หัวใจ" => Some("huachai"),
        "ความรัก" => Some("khwamrak"),
        "ไม่" => Some("mai"),
        "ใช่" => Some("chai"),
        "และ" => Some("lae"),
        "แต่" => Some("tae"),
        "สวัสดี" => Some("sawatdi"),
        "ขอบคุณ" => Some("khopkhun"),
        "ขอโทษ" => Some("khothot"),
        "ไทย" => Some("thai"),
        _ => None,
    }
}

pub fn romanize_thai_segment(chars: &[char]) -> String {
    let text: String = chars.iter().collect();
    if let Some(d) = thai_word_dict(&text) {
        return d.to_string();
    }
    let mut parts: Vec<String> = Vec::new();
    let len = chars.len();
    let mut i = 0usize;
    while i < len {
        let mut matched = false;
        for l in (2..=6).rev() {
            if i + l <= len {
                let sub: String = chars[i..i + l].iter().collect();
                if let Some(d) = thai_word_dict(&sub) {
                    parts.push(d.to_string());
                    i += l;
                    matched = true;
                    break;
                }
            }
        }
        if matched {
            continue;
        }
        let (syl, consumed) = parse_thai_syllable(chars, i);
        if consumed > 0 {
            if !syl.is_empty() {
                parts.push(syl);
            }
            i += consumed;
        } else {
            i += 1;
        }
    }
    parts.join(" ")
}

fn parse_thai_syllable(chars: &[char], start: usize) -> (String, usize) {
    let len = chars.len();
    let mut i = start;
    let pre_vowel = if i < len && matches!(chars[i], 'เ' | 'แ' | 'โ' | 'ใ' | 'ไ') {
        let pv = chars[i];
        i += 1;
        Some(pv)
    } else {
        None
    };

    if i >= len {
        let r = match pre_vowel {
            Some('ใ' | 'ไ') => "ai",
            Some('เ') => "e",
            Some('แ') => "ae",
            Some('โ') => "o",
            _ => "",
        };
        return (r.to_string(), i - start);
    }

    let initial = if i + 1 < len {
        if let Some(cl) = thai_cluster(chars[i], chars[i + 1]) {
            i += 2;
            cl
        } else if let Some(ic) = thai_initial(chars[i]) {
            i += 1;
            ic
        } else {
            return (String::new(), 1);
        }
    } else if let Some(ic) = thai_initial(chars[i]) {
        i += 1;
        ic
    } else {
        return (String::new(), 1);
    };

    let skip_tones = |idx: &mut usize| {
        while *idx < len && ('\u{0E48}'..='\u{0E4B}').contains(&chars[*idx]) {
            *idx += 1;
        }
    };
    skip_tones(&mut i);

    if i + 1 < len && chars[i] == 'ร' && chars[i + 1] == 'ร' {
        i += 2;
        skip_tones(&mut i);
        if i < len
            && !thai_is_followed_by_vowel(chars, i)
            && let Some(fc) = thai_final(chars[i])
        {
            i += 1;
            return (format!("{initial}a{fc}"), i - start);
        }
        return (format!("{initial}an"), i - start);
    }

    let mut vowel = String::new();
    let mut final_c = "";

    match pre_vowel {
        Some('ใ' | 'ไ') => {
            vowel = "ai".to_string();
            skip_tones(&mut i);
        }
        Some('เ') => {
            skip_tones(&mut i);
            if i + 1 < len && chars[i] == 'า' && chars[i + 1] == 'ะ' {
                vowel = "o".to_string();
                i += 2;
            } else if i < len && chars[i] == 'า' {
                vowel = "ao".to_string();
                i += 1;
            } else if i < len && (chars[i] == 'ี' || chars[i] == 'ิ') {
                let next_idx = if i + 1 < len && ('\u{0E48}'..='\u{0E4B}').contains(&chars[i + 1]) {
                    i + 2
                } else {
                    i + 1
                };
                if next_idx < len && chars[next_idx] == 'ย' {
                    vowel = "ia".to_string();
                    i = next_idx + 1;
                } else {
                    vowel = "oe".to_string();
                    i = next_idx;
                }
            } else if i < len && (chars[i] == 'ื' || chars[i] == 'ึ') {
                let next_idx = if i + 1 < len && ('\u{0E48}'..='\u{0E4B}').contains(&chars[i + 1]) {
                    i + 2
                } else {
                    i + 1
                };
                if next_idx < len && chars[next_idx] == 'อ' {
                    vowel = "uea".to_string();
                    i = next_idx + 1;
                } else {
                    vowel = "ue".to_string();
                    i = next_idx;
                }
            } else if i < len && chars[i] == '็' {
                vowel = "e".to_string();
                i += 1;
            } else if i + 1 < len && chars[i] == 'อ' && chars[i + 1] == 'ะ' {
                vowel = "oe".to_string();
                i += 2;
            } else if i < len && chars[i] == 'ะ' {
                vowel = "e".to_string();
                i += 1;
            } else if i < len && chars[i] == 'อ' {
                vowel = "oe".to_string();
                i += 1;
            } else if i < len && chars[i] == 'ย' {
                vowel = "oei".to_string();
                i += 1;
            } else if i < len && chars[i] == 'ว' {
                vowel = "eo".to_string();
                i += 1;
            } else {
                vowel = "e".to_string();
            }
        }
        Some('แ') => {
            skip_tones(&mut i);
            if i < len && (chars[i] == 'ะ' || chars[i] == '็') {
                vowel = "ae".to_string();
                i += 1;
            } else if i < len && chars[i] == 'ว' {
                vowel = "aeo".to_string();
                i += 1;
            } else {
                vowel = "ae".to_string();
            }
        }
        Some('โ') => {
            skip_tones(&mut i);
            if i < len && chars[i] == 'ะ' {
                i += 1;
            }
            vowel = "o".to_string();
        }
        _ => {
            skip_tones(&mut i);
            if i < len {
                match chars[i] {
                    'ะ' | 'า' => {
                        vowel = "a".to_string();
                        i += 1;
                    }
                    'ั' => {
                        i += 1;
                        skip_tones(&mut i);
                        if i < len && chars[i] == 'ว' {
                            vowel = "ua".to_string();
                            i += 1;
                        } else {
                            vowel = "a".to_string();
                        }
                    }
                    'ำ' => {
                        vowel = "am".to_string();
                        i += 1;
                    }
                    'ิ' => {
                        i += 1;
                        skip_tones(&mut i);
                        if i < len && chars[i] == 'ว' {
                            vowel = "io".to_string();
                            i += 1;
                        } else {
                            vowel = "i".to_string();
                        }
                    }
                    'ี' => {
                        vowel = "i".to_string();
                        i += 1;
                    }
                    'ึ' => {
                        vowel = "ue".to_string();
                        i += 1;
                    }
                    'ื' => {
                        i += 1;
                        skip_tones(&mut i);
                        if i < len && chars[i] == 'อ' {
                            i += 1;
                        }
                        vowel = "ue".to_string();
                    }
                    'ุ' => {
                        i += 1;
                        skip_tones(&mut i);
                        if i < len && chars[i] == 'ย' {
                            vowel = "ui".to_string();
                            i += 1;
                        } else {
                            vowel = "u".to_string();
                        }
                    }
                    'ู' => {
                        vowel = "u".to_string();
                        i += 1;
                    }
                    '็' | 'อ' => {
                        vowel = "o".to_string();
                        i += 1;
                    }
                    'ว' if i + 1 < len
                        && (thai_final(chars[i + 1]).is_some() || chars[i + 1] == 'ย') =>
                    {
                        vowel = "ua".to_string();
                        i += 1;
                    }
                    _ => {}
                }
            }
        }
    }

    skip_tones(&mut i);

    if i < len {
        let garan = (i + 1 < len && chars[i + 1] == '\u{0E4C}')
            || (i + 2 < len && chars[i + 2] == '\u{0E4C}');
        if garan {
            while i < len && chars[i] != '\u{0E4C}' {
                i += 1;
            }
            if i < len && chars[i] == '\u{0E4C}' {
                i += 1;
            }
        } else if !thai_is_followed_by_vowel(chars, i) {
            match chars[i] {
                'ย' => match vowel.as_str() {
                    "a" => {
                        vowel = "ai".to_string();
                        i += 1;
                    }
                    "o" => {
                        vowel = "oi".to_string();
                        i += 1;
                    }
                    "u" => {
                        vowel = "ui".to_string();
                        i += 1;
                    }
                    "ua" => {
                        vowel = "uai".to_string();
                        i += 1;
                    }
                    "uea" => {
                        vowel = "ueai".to_string();
                        i += 1;
                    }
                    "oe" => {
                        vowel = "oei".to_string();
                        i += 1;
                    }
                    _ => {}
                },
                'ว' => match vowel.as_str() {
                    "a" => {
                        vowel = "ao".to_string();
                        i += 1;
                    }
                    "i" => {
                        vowel = "io".to_string();
                        i += 1;
                    }
                    "ia" => {
                        vowel = "iao".to_string();
                        i += 1;
                    }
                    _ => {}
                },
                c => {
                    if let Some(fc) = thai_final(c) {
                        final_c = fc;
                        i += 1;
                    }
                }
            }
        }
    }

    if vowel.is_empty() {
        vowel = if final_c.is_empty() { "a" } else { "o" }.to_string();
    }

    (format!("{initial}{vowel}{final_c}"), i - start)
}
