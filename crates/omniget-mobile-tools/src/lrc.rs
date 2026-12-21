//! LRC 歌词（音乐播放器同步歌词）：解析 `[mm:ss.xx]` 时间戳、`[offset:±ms]`、元数据标签，按时间找当前行。

use serde::Serialize;

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Line {
    pub ms: u64,
    pub text: String,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize)]
pub struct Lyrics {
    pub title: Option<String>,
    pub artist: Option<String>,
    pub album: Option<String>,
    pub lines: Vec<Line>,
    /// 没有时间戳的纯文本歌词
    pub plain: bool,
}

fn stamp(tag: &str) -> Option<u64> {
    let (m, rest) = tag.split_once(':')?;
    let m: u64 = m.trim().parse().ok()?;
    let (s, frac) = rest.split_once(['.', ':']).unwrap_or((rest, "0"));
    let s: u64 = s.trim().parse().ok()?;
    if s >= 60 || frac.is_empty() || !frac.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let f: u64 = frac.parse().ok()?;
    let ms = match frac.len() {
        1 => f * 100,
        2 => f * 10,
        3 => f,
        _ => f / 10u64.pow(frac.len() as u32 - 3),
    };
    Some(m * 60_000 + s * 1000 + ms)
}

pub fn parse(text: &str) -> Lyrics {
    let mut out = Lyrics::default();
    let mut offset: i64 = 0;
    let mut loose = Vec::new();
    for raw in text.lines() {
        let mut rest = raw.trim().trim_start_matches('\u{feff}');
        let mut times = Vec::new();
        while let Some(body) = rest.strip_prefix('[') {
            let Some(end) = body.find(']') else { break };
            let tag = &body[..end];
            rest = &body[end + 1..];
            if let Some(t) = stamp(tag) {
                times.push(t);
                continue;
            }
            if let Some((k, v)) = tag.split_once(':') {
                let v = v.trim().to_string();
                match k.trim().to_ascii_lowercase().as_str() {
                    "ti" => out.title = Some(v),
                    "ar" => out.artist = Some(v),
                    "al" => out.album = Some(v),
                    "offset" => offset = v.parse().unwrap_or(0),
                    _ => {}
                }
            }
        }
        let words = rest.trim().to_string();
        if times.is_empty() {
            if !words.is_empty() {
                loose.push(words);
            }
            continue;
        }
        for t in times {
            out.lines.push(Line { ms: t, text: words.clone() });
        }
    }
    if out.lines.is_empty() {
        out.plain = true;
        out.lines = loose.into_iter().map(|text| Line { ms: 0, text }).collect();
        return out;
    }
    // LRC 规范：offset 为正表示歌词提前
    for l in &mut out.lines {
        l.ms = (l.ms as i64 - offset).max(0) as u64;
    }
    out.lines.sort_by_key(|l| l.ms);
    out
}

/// 播放到 `ms` 时应高亮的行
pub fn current(lyrics: &Lyrics, ms: u64) -> Option<usize> {
    if lyrics.plain {
        return None;
    }
    match lyrics.lines.partition_point(|l| l.ms <= ms) {
        0 => None,
        n => Some(n - 1),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_tags_repeated_stamps_and_offset() {
        let l = parse("\u{feff}[ti:Song]\n[ar:Band]\n[offset:500]\n[00:12.00][01:02.5]Chorus\n[00:05.123] Intro \n\n[xx:yy]noise");
        assert_eq!(l.title.as_deref(), Some("Song"));
        assert_eq!(l.artist.as_deref(), Some("Band"));
        assert!(!l.plain);
        let got: Vec<(u64, &str)> = l.lines.iter().map(|x| (x.ms, x.text.as_str())).collect();
        assert_eq!(got, vec![(4623, "Intro"), (11500, "Chorus"), (62000, "Chorus")]);
        assert_eq!(current(&l, 0), None);
        assert_eq!(current(&l, 11500), Some(1));
        assert_eq!(current(&l, 999_999), Some(2));
    }

    #[test]
    fn plain_text_is_kept_without_sync() {
        let l = parse("first line\nsecond line");
        assert!(l.plain);
        assert_eq!(l.lines.len(), 2);
        assert_eq!(current(&l, 5000), None);
        assert_eq!(stamp("1:02:3"), Some(62_300));
        assert_eq!(stamp("00:61.00"), None);
    }
}
