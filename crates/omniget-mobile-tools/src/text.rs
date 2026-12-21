//! 文案工具（新增，给内容创作者用）：字数、读时、各平台的字数上限、话题标签、提及、链接，还有大小写转换和 slug。

use serde_json::{json, Value};

/// (平台, 位置, 上限字符数, 话题上限)
pub const LIMITS: &[(&str, &str, usize, Option<usize>)] = &[
    ("X", "post", 280, None),
    ("Instagram", "caption", 2200, Some(30)),
    ("TikTok", "caption", 4000, None),
    ("YouTube", "title", 100, None),
    ("YouTube", "description", 5000, Some(15)),
    ("Facebook", "post", 63206, None),
    ("LinkedIn", "post", 3000, None),
    ("Threads", "post", 500, None),
    ("Pinterest", "description", 500, None),
];

fn tokens(text: &str, mark: char) -> Vec<String> {
    let mut out: Vec<String> = Vec::new();
    for word in text.split(|c: char| c.is_whitespace()) {
        for piece in word.split(mark).skip(1) {
            let tag: String = piece.chars().take_while(|c| c.is_alphanumeric() || *c == '_').collect();
            if !tag.is_empty() {
                let t = format!("{mark}{tag}");
                if !out.iter().any(|o| o.eq_ignore_ascii_case(&t)) {
                    out.push(t);
                }
            }
        }
    }
    out
}

pub fn analyze(text: &str, wpm: usize) -> Value {
    let chars = text.chars().count();
    let words = text.split_whitespace().count();
    let sentences = text.split(['.', '!', '?', '。', '！', '？']).filter(|s| s.trim().chars().any(char::is_alphanumeric)).count();
    let paragraphs = text.split("\n\n").filter(|p| !p.trim().is_empty()).count();
    let hashtags = tokens(text, '#');
    let mentions = tokens(text, '@');
    let links: Vec<&str> = text.split_whitespace().filter(|w| w.starts_with("http://") || w.starts_with("https://")).collect();
    let secs = (words * 60).div_ceil(wpm.max(60));
    let limits: Vec<Value> = LIMITS
        .iter()
        .map(|(p, place, max, tags)| {
            json!({
                "platform": p, "place": place, "max": max, "left": *max as i64 - chars as i64,
                "fits": chars <= *max && tags.is_none_or(|t| hashtags.len() <= t),
                "maxHashtags": tags,
            })
        })
        .collect();
    json!({
        "chars": chars, "charsNoSpaces": text.chars().filter(|c| !c.is_whitespace()).count(),
        "words": words, "sentences": sentences, "paragraphs": paragraphs,
        "readSeconds": secs, "speakSeconds": (words * 60).div_ceil(150),
        "hashtags": hashtags, "mentions": mentions, "links": links, "limits": limits,
    })
}

pub fn case(text: &str, style: &str) -> Result<String, String> {
    let words = || text.split(|c: char| !c.is_alphanumeric()).filter(|w| !w.is_empty()).map(str::to_lowercase);
    let cap = |w: &str| {
        let mut c = w.chars();
        c.next().map(|f| f.to_uppercase().chain(c).collect::<String>()).unwrap_or_default()
    };
    Ok(match style {
        "upper" => text.to_uppercase(),
        "lower" => text.to_lowercase(),
        "title" => text.split(' ').map(|w| cap(&w.to_lowercase())).collect::<Vec<_>>().join(" "),
        "sentence" => {
            let mut out = String::new();
            let mut start = true;
            for ch in text.to_lowercase().chars() {
                if start && ch.is_alphabetic() {
                    out.extend(ch.to_uppercase());
                    start = false;
                } else {
                    out.push(ch);
                }
                if matches!(ch, '.' | '!' | '?' | '\n') {
                    start = true;
                }
            }
            out
        }
        "slug" => words().collect::<Vec<_>>().join("-"),
        "snake" => words().collect::<Vec<_>>().join("_"),
        "camel" => words().enumerate().map(|(i, w)| if i == 0 { w } else { cap(&w) }).collect(),
        "hashtag" => format!("#{}", words().map(|w| cap(&w)).collect::<String>()),
        other => return Err(format!("unknown case \"{other}\"")),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn counts_and_platform_limits() {
        let t = "Halo semua! Video baru tentang #RustLang dan #rustlang, cek @omniget.\n\nLink: https://example.com ya.";
        let a = analyze(t, 200);
        assert_eq!(a["words"], 13);
        assert_eq!(a["paragraphs"], 2);
        assert_eq!(a["hashtags"], json!(["#RustLang"]));
        assert_eq!(a["mentions"], json!(["@omniget"]));
        assert_eq!(a["links"], json!(["https://example.com"]));
        assert_eq!(a["readSeconds"], 4);
        let x = &a["limits"][0];
        assert_eq!(x["platform"], "X");
        assert_eq!(x["fits"], true);
        let long = "a".repeat(281);
        assert_eq!(analyze(&long, 200)["limits"][0]["fits"], false);
        let tags: String = (0..31).map(|i| format!("#t{i} ")).collect();
        let ig = analyze(&tags, 200)["limits"].as_array().unwrap().iter().find(|l| l["platform"] == "Instagram").cloned().unwrap();
        assert_eq!(ig["fits"], false);
    }

    #[test]
    fn case_styles() {
        assert_eq!(case("halo DUNIA rust", "title").unwrap(), "Halo Dunia Rust");
        assert_eq!(case("HALO. apa kabar? baik", "sentence").unwrap(), "Halo. Apa kabar? Baik");
        assert_eq!(case("Cara Install Rust di HP!", "slug").unwrap(), "cara-install-rust-di-hp");
        assert_eq!(case("user name id", "camel").unwrap(), "userNameId");
        assert_eq!(case("tips belajar coding", "hashtag").unwrap(), "#TipsBelajarCoding");
        assert_eq!(case("a b", "snake").unwrap(), "a_b");
        assert!(case("a", "x").is_err());
    }
}
