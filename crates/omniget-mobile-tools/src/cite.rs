//! 引用生成（新增，给学生和研究者用）：把 Crossref 的 DOI 元数据或手填的字段排成 APA 7、MLA 9、IEEE、BibTeX。

use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Work {
    /// article | book | web
    pub kind: String,
    pub title: String,
    /// "姓, 名"
    pub authors: Vec<(String, String)>,
    pub year: Option<i32>,
    pub container: String,
    pub volume: String,
    pub issue: String,
    pub pages: String,
    pub publisher: String,
    pub doi: String,
    pub url: String,
    pub accessed: String,
}

pub fn doi_of(input: &str) -> Option<String> {
    let t = input.trim();
    let start = t.find("10.")?;
    let doi = t[start..].trim_end_matches(['.', ',', ' ']).to_string();
    doi.contains('/').then_some(doi)
}

pub fn crossref_url(doi: &str) -> String {
    format!("https://api.crossref.org/works/{}", urlencoding::encode(doi))
}

pub fn from_crossref(body: &Value) -> Result<Work, String> {
    let m = body.get("message").unwrap_or(body);
    let first = |k: &str| m[k].as_array().and_then(|a| a.first()).and_then(Value::as_str).unwrap_or("").to_string();
    let title = first("title");
    if title.is_empty() {
        return Err("Crossref returned no title for this DOI".into());
    }
    let authors = m["author"]
        .as_array()
        .map(|a| {
            a.iter()
                .filter_map(|p| {
                    let fam = p["family"].as_str().or(p["name"].as_str())?;
                    Some((fam.to_string(), p["given"].as_str().unwrap_or("").to_string()))
                })
                .collect()
        })
        .unwrap_or_default();
    let year = ["published-print", "published-online", "issued", "created"]
        .iter()
        .find_map(|k| m[*k]["date-parts"][0][0].as_i64())
        .map(|y| y as i32);
    let kind = match m["type"].as_str().unwrap_or("") {
        "book" | "monograph" | "edited-book" | "reference-book" => "book",
        _ => "article",
    };
    let s = |k: &str| m[k].as_str().unwrap_or("").to_string();
    Ok(Work {
        kind: kind.into(),
        title,
        authors,
        year,
        container: first("container-title"),
        volume: s("volume"),
        issue: s("issue"),
        pages: s("page"),
        publisher: s("publisher"),
        doi: s("DOI"),
        url: s("URL"),
        accessed: String::new(),
    })
}

fn initials(given: &str) -> String {
    given.split([' ', '-']).filter(|p| !p.is_empty()).map(|p| format!("{}.", p.chars().next().unwrap_or(' '))).collect::<Vec<_>>().join(" ")
}

/// IEEE 的作者表：两人用 and，三人以上用逗号再加 ", and"
fn ieee_names(names: &[String]) -> String {
    match names {
        [] => String::new(),
        [one] => one.clone(),
        [a, b] => format!("{a} and {b}"),
        [rest @ .., last] => format!("{}, and {last}", rest.join(", ")),
    }
}

fn year(w: &Work) -> String {
    w.year.map(|y| y.to_string()).unwrap_or_else(|| "n.d.".into())
}

fn link(w: &Work) -> String {
    if !w.doi.is_empty() {
        format!("https://doi.org/{}", w.doi)
    } else {
        w.url.clone()
    }
}

pub fn apa(w: &Work) -> String {
    let names: Vec<String> = w.authors.iter().take(20).map(|(f, g)| if g.is_empty() { f.clone() } else { format!("{f}, {}", initials(g)) }).collect();
    let who = match names.len() {
        0 => String::new(),
        1 => names[0].clone(),
        n => format!("{}, & {}", names[..n - 1].join(", "), names[n - 1]),
    };
    let mut out = if who.is_empty() { format!("{}. ({}).", w.title, year(w)) } else { format!("{who} ({}). {}.", year(w), w.title) };
    if w.kind == "article" && !w.container.is_empty() {
        out.push_str(&format!(" {}", w.container));
        if !w.volume.is_empty() {
            out.push_str(&format!(", {}", w.volume));
            if !w.issue.is_empty() {
                out.push_str(&format!("({})", w.issue));
            }
        }
        if !w.pages.is_empty() {
            out.push_str(&format!(", {}", w.pages.replace('-', "–")));
        }
        out.push('.');
    } else if !w.publisher.is_empty() {
        out.push_str(&format!(" {}.", w.publisher));
    }
    let l = link(w);
    if !l.is_empty() {
        out.push_str(&format!(" {l}"));
    }
    out.replace("..", ".")
}

pub fn mla(w: &Work) -> String {
    let who = match w.authors.as_slice() {
        [] => String::new(),
        [(f, g)] => format!("{f}, {g}. "),
        [(f, g), (f2, g2)] => format!("{f}, {g}, and {g2} {f2}. "),
        [(f, g), ..] => format!("{f}, {g}, et al. "),
    };
    let mut out = format!("{who}\"{}.\"", w.title);
    let mut parts = Vec::new();
    if !w.container.is_empty() {
        parts.push(w.container.clone());
    }
    if !w.volume.is_empty() {
        parts.push(format!("vol. {}", w.volume));
    }
    if !w.issue.is_empty() {
        parts.push(format!("no. {}", w.issue));
    }
    if w.kind == "book" && !w.publisher.is_empty() {
        parts.push(w.publisher.clone());
    }
    parts.push(year(w));
    if !w.pages.is_empty() {
        parts.push(format!("pp. {}", w.pages));
    }
    let l = link(w);
    if !l.is_empty() {
        parts.push(l.trim_start_matches("https://").to_string());
    }
    let tail = parts.join(", ");
    out.push_str(&format!(" {tail}"));
    if !tail.ends_with('.') {
        out.push('.');
    }
    out
}

pub fn ieee(w: &Work) -> String {
    let names: Vec<String> = w.authors.iter().map(|(f, g)| if g.is_empty() { f.clone() } else { format!("{} {f}", initials(g)) }).collect();
    let who = if names.len() > 6 { format!("{} et al.", names[0]) } else { ieee_names(&names) };
    let mut out = format!("{who}, \"{},\"", w.title);
    if !w.container.is_empty() {
        out.push_str(&format!(" {}", w.container));
    }
    if !w.volume.is_empty() {
        out.push_str(&format!(", vol. {}", w.volume));
    }
    if !w.issue.is_empty() {
        out.push_str(&format!(", no. {}", w.issue));
    }
    if !w.pages.is_empty() {
        out.push_str(&format!(", pp. {}", w.pages));
    }
    out.push_str(&format!(", {}", year(w)));
    if !w.doi.is_empty() {
        out.push_str(&format!(", doi: {}", w.doi));
    }
    out.push('.');
    out.trim_start_matches(", ").to_string()
}

pub fn bibtex(w: &Work) -> String {
    let first = w.authors.first().map(|(f, _)| f.as_str()).unwrap_or("anon");
    let word = w.title.split_whitespace().find(|t| t.len() > 3).unwrap_or("work");
    let key: String = format!("{first}{}{word}", w.year.unwrap_or(0)).chars().filter(|c| c.is_ascii_alphanumeric()).collect::<String>().to_lowercase();
    let kind = if w.kind == "book" { "book" } else { "article" };
    let mut fields = vec![("title", format!("{{{}}}", w.title))];
    if !w.authors.is_empty() {
        fields.push(("author", w.authors.iter().map(|(f, g)| format!("{f}, {g}")).collect::<Vec<_>>().join(" and ")));
    }
    let mut add = |k: &'static str, v: &str| {
        if !v.is_empty() {
            fields.push((k, v.to_string()));
        }
    };
    add(if kind == "book" { "publisher" } else { "journal" }, if kind == "book" { &w.publisher } else { &w.container });
    add("volume", &w.volume);
    add("number", &w.issue);
    add("pages", &w.pages.replace('-', "--"));
    add("doi", &w.doi);
    if let Some(y) = w.year {
        fields.push(("year", y.to_string()));
    }
    let body: Vec<String> = fields.iter().map(|(k, v)| format!("  {k} = {{{v}}}")).collect();
    format!("@{kind}{{{key},\n{}\n}}", body.join(",\n"))
}

pub fn all(w: &Work) -> Value {
    serde_json::json!({ "apa": apa(w), "mla": mla(w), "ieee": ieee(w), "bibtex": bibtex(w), "work": w })
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn sample() -> Value {
        json!({"message": {
            "title": ["Nanometre-scale thermometry in a living cell"],
            "author": [{"given": "G.", "family": "Kucsko"}, {"given": "Peter Christian", "family": "Maurer"}, {"given": "M. D.", "family": "Lukin"}],
            "published-print": {"date-parts": [[2013, 8, 1]]},
            "container-title": ["Nature"], "volume": "500", "issue": "7460", "page": "54-58",
            "publisher": "Springer", "DOI": "10.1038/nature12373", "type": "journal-article"
        }})
    }

    #[test]
    fn finds_doi_in_links_and_text() {
        assert_eq!(doi_of("https://doi.org/10.1038/nature12373.").as_deref(), Some("10.1038/nature12373"));
        assert_eq!(doi_of("doi:10.1000/xyz123"), Some("10.1000/xyz123".into()));
        assert_eq!(doi_of("no doi here 10.5"), None);
        assert_eq!(crossref_url("10.1/a b"), "https://api.crossref.org/works/10.1%2Fa%20b");
    }

    #[test]
    fn formats_a_journal_article() {
        let w = from_crossref(&sample()).unwrap();
        assert_eq!(w.year, Some(2013));
        assert_eq!(apa(&w), "Kucsko, G., Maurer, P. C., & Lukin, M. D. (2013). Nanometre-scale thermometry in a living cell. Nature, 500(7460), 54–58. https://doi.org/10.1038/nature12373");
        assert_eq!(mla(&w), "Kucsko, G., et al. \"Nanometre-scale thermometry in a living cell.\" Nature, vol. 500, no. 7460, 2013, pp. 54-58, doi.org/10.1038/nature12373.");
        assert_eq!(ieee(&w), "G. Kucsko, P. C. Maurer, and M. D. Lukin, \"Nanometre-scale thermometry in a living cell,\" Nature, vol. 500, no. 7460, pp. 54-58, 2013, doi: 10.1038/nature12373.");
        let b = bibtex(&w);
        assert!(b.starts_with("@article{kucsko2013nanometrescale,"), "{b}");
        assert!(b.contains("pages = {54--58}") && b.contains("journal = {Nature}"));
        assert!(from_crossref(&json!({"message": {}})).is_err());
    }

    #[test]
    fn formats_a_book_without_year() {
        let w = Work { kind: "book".into(), title: "Belajar Rust".into(), authors: vec![("Ando".into(), "Zen".into())], publisher: "Gramedia".into(), ..Default::default() };
        assert_eq!(apa(&w), "Ando, Z. (n.d.). Belajar Rust. Gramedia.");
        assert_eq!(mla(&w), "Ando, Zen. \"Belajar Rust.\" Gramedia, n.d.");
        assert!(bibtex(&w).starts_with("@book{ando0belajar,"));
    }
}
