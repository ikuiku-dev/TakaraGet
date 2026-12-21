//! 统一入口：`run(tool, op, args_json)` → JSON 字符串。
//! 成功：`{"ok":true,"data":…}`；失败：`{"ok":false,"error":{"code":…,"message":…}}`。
//! 手机端只认这一个函数，新增工具只要在这里加一个分支。

use std::path::{Path, PathBuf};

use serde::de::DeserializeOwned;
use serde_json::{json, Value};

use crate::transfer::{self, Auth, Connection, Protocol, TransferError};

/// 每个工具的 id（和桌面端一致的 36 个，加上手机端新增的），手机端用它排目录
pub const TOOLS: &[(&str, &str, &[&str])] = &[
    ("devtools", "dev", &["util", "http"]),
    ("api", "dev", &["send"]),
    ("scrape", "dev", &["fetch", "select"]),
    ("converter", "make", &["data", "formats"]),
    ("pdf", "make", &["inspect", "compress", "images", "merge", "pages", "organize"]),
    ("motion", "design", &["lottie", "timeline"]),
    ("board", "design", &["list", "create", "read", "save", "rename", "duplicate", "delete"]),
    ("transfer", "files", &["list", "download", "upload", "mkdir", "rename", "remove"]),
    ("research", "research", &["key_status", "key_set", "key_clear", "platforms", "search", "call", "usage"]),
    ("read", "media", &["books", "opds"]),
    ("video", "media", &["m3u", "subtitles"]),
    ("photos", "media", &["duplicates"]),
    ("icons", "design", &["collections", "search", "icons"]),
    ("fonts", "design", &["list", "details"]),
    ("palette", "design", &["inspect", "contrast", "scale", "gradient", "from_oklch", "extract"]),
    ("music", "media", &["lyrics"]),
    ("washmybelly", "files", &["scan"]),
    ("league", "fun", &["champions", "champion"]),
    ("components", "design", &["list", "item"]),
    ("study", "study", &["import", "review", "quiz", "due"]),
    ("cite", "study", &["doi", "format"]),
    ("table", "study", &["describe", "filter", "sort", "group", "histogram"]),
    ("text", "make", &["analyze", "case"]),
    ("qr", "make", &["make"]),
    ("cutout", "make", &["cut"]),
    ("branding", "design", &["kit"]),
];

#[derive(Debug)]
pub struct Failure {
    pub code: String,
    pub message: String,
}

impl Failure {
    fn new(code: &str, message: impl Into<String>) -> Self {
        Self { code: code.into(), message: message.into() }
    }
}

impl From<String> for Failure {
    fn from(m: String) -> Self {
        Self::new("failed", m)
    }
}

impl From<&str> for Failure {
    fn from(m: &str) -> Self {
        Self::new("failed", m)
    }
}

impl From<crate::devtools::DevError> for Failure {
    fn from(e: crate::devtools::DevError) -> Self {
        Self::new(e.code(), e.to_string())
    }
}

impl From<crate::pdf::PdfError> for Failure {
    fn from(e: crate::pdf::PdfError) -> Self {
        Self::new(e.code(), e.to_string())
    }
}

impl From<TransferError> for Failure {
    fn from(e: TransferError) -> Self {
        Self::new(e.code(), e.to_string())
    }
}

impl From<crate::board::BoardError> for Failure {
    fn from(e: crate::board::BoardError) -> Self {
        Self::new("board", e.to_string())
    }
}

impl From<crate::icons::IconsError> for Failure {
    fn from(e: crate::icons::IconsError) -> Self {
        Self::new(e.code, e.message)
    }
}

type Out = Result<Value, Failure>;

pub async fn run(tool: &str, op: &str, args_json: &str) -> String {
    let args: Value = if args_json.trim().is_empty() {
        Value::Object(Default::default())
    } else {
        match serde_json::from_str(args_json) {
            Ok(v) => v,
            Err(e) => return wrap(Err(Failure::new("bad_args", format!("arguments are not JSON: {e}")))),
        }
    };
    wrap(dispatch(tool, op, &args).await)
}

fn wrap(r: Out) -> String {
    match r {
        Ok(data) => json!({ "ok": true, "data": data }),
        Err(f) => json!({ "ok": false, "error": { "code": f.code, "message": f.message } }),
    }
    .to_string()
}

fn s<'a>(a: &'a Value, k: &str) -> Result<&'a str, Failure> {
    a[k].as_str().ok_or_else(|| Failure::new("bad_args", format!("missing \"{k}\"")))
}

fn opt<'a>(a: &'a Value, k: &str) -> &'a str {
    a[k].as_str().unwrap_or("")
}

fn parse<T: DeserializeOwned>(a: &Value) -> Result<T, Failure> {
    serde_json::from_value(a.clone()).map_err(|e| Failure::new("bad_args", e.to_string()))
}

fn to_json<T: serde::Serialize>(v: T) -> Out {
    serde_json::to_value(v).map_err(|e| Failure::new("failed", e.to_string()))
}

fn data_dir() -> Result<PathBuf, Failure> {
    crate::shim::paths::app_data_dir().ok_or_else(|| Failure::new("not_ready", "the app has not set its data folder yet"))
}

async fn blocking<T: Send + 'static>(f: impl FnOnce() -> Result<T, Failure> + Send + 'static) -> Result<T, Failure> {
    tokio::task::spawn_blocking(f).await.map_err(|e| Failure::new("failed", e.to_string()))?
}

fn client() -> Result<reqwest::Client, Failure> {
    crate::shim::http_client::apply_global_proxy(reqwest::Client::builder())
        .user_agent(concat!("TakaraGet-Android/", env!("CARGO_PKG_VERSION")))
        .timeout(std::time::Duration::from_secs(30))
        .build()
        .map_err(|e| Failure::new("network", e.to_string()))
}

async fn get_text(url: &str) -> Result<String, Failure> {
    let r = client()?.get(url).send().await.map_err(|e| Failure::new("network", e.to_string()))?;
    let status = r.status();
    let body = r.text().await.map_err(|e| Failure::new("network", e.to_string()))?;
    if !status.is_success() {
        return Err(Failure::new("http_status", format!("{url} answered {status}")));
    }
    Ok(body)
}

async fn get_json(url: &str) -> Out {
    serde_json::from_str(&get_text(url).await?).map_err(|e| Failure::new("bad_reply", format!("{url} did not send JSON: {e}")))
}

async fn dispatch(tool: &str, op: &str, a: &Value) -> Out {
    match tool {
        "tools" => Ok(json!(TOOLS.iter().map(|(id, group, ops)| json!({ "id": id, "group": group, "ops": ops })).collect::<Vec<_>>())),
        "devtools" | "api" => devtools(op, a).await,
        "scrape" => scrape(op, a).await,
        "converter" => converter(op, a),
        "pdf" => pdf(op, a).await,
        "motion" => motion(op, a).await,
        "board" => board(op, a).await,
        "transfer" => transfer_op(op, a).await,
        "research" => research(op, a).await,
        "read" => read(op, a).await,
        "video" => video(op, a).await,
        "photos" => photos(op, a).await,
        "icons" => icons(op, a).await,
        "fonts" => fonts(op, a).await,
        "palette" => palette(op, a).await,
        "music" => music(op, a),
        "washmybelly" => wash(op, a).await,
        "league" => league(op, a).await,
        "components" => components(op, a).await,
        "study" => study(op, a),
        "cite" => cite(op, a).await,
        "table" => table(op, a),
        "text" => text(op, a),
        "qr" => qr(op, a),
        "cutout" => cutout(op, a).await,
        "branding" if op == "kit" => Ok(crate::branding::kit(a)?),
        "branding" => Err(unknown("branding", op)),
        other => Err(Failure::new("unknown_tool", format!("no tool \"{other}\""))),
    }
}

fn unknown(tool: &str, op: &str) -> Failure {
    Failure::new("unknown_op", format!("{tool} has no \"{op}\""))
}

async fn devtools(op: &str, a: &Value) -> Out {
    use crate::devtools::{http, util};
    match op {
        "http" | "send" => to_json(http::send(parse::<http::HttpRequest>(a)?).await?),
        "util" => {
            let (inner, args) = (s(a, "op")?.to_string(), a["args"].clone());
            blocking(move || util::run(&inner, &args).map_err(Failure::from)).await
        }
        _ => Err(unknown("devtools", op)),
    }
}

async fn scrape(op: &str, a: &Value) -> Out {
    use crate::devtools::scrape as sc;
    match op {
        "fetch" => to_json(sc::fetch(parse::<sc::FetchRequest>(a)?).await?),
        "select" => to_json(sc::select_from(parse::<sc::SelectRequest>(a)?).await?),
        _ => Err(unknown("scrape", op)),
    }
}

const DATA_FORMATS: &[&str] = &["json", "yaml", "toml", "xml", "csv", "tsv", "plist", "ini", "env", "query"];

fn converter(op: &str, a: &Value) -> Out {
    use crate::convert::{data, ConvertOptions};
    match op {
        "formats" => Ok(json!(DATA_FORMATS)),
        "data" => {
            let (from, to) = (s(a, "from")?.to_ascii_lowercase(), s(a, "to")?.to_ascii_lowercase());
            let opts = ConvertOptions { pretty: a["pretty"].as_bool(), sort_keys: a["sortKeys"].as_bool(), ..Default::default() };
            let out = data::convert_bytes(s(a, "input")?.as_bytes(), &from, &to, &opts)?;
            Ok(json!({ "output": String::from_utf8_lossy(&out), "bytes": out.len() }))
        }
        _ => Err(unknown("converter", op)),
    }
}

fn out_path(a: &Value, input: &Path, suffix: &str) -> PathBuf {
    match a["out"].as_str() {
        Some(o) if !o.is_empty() => PathBuf::from(o),
        _ => {
            let stem = input.file_stem().and_then(|x| x.to_str()).unwrap_or("document");
            input.with_file_name(format!("{stem}{suffix}.pdf"))
        }
    }
}

async fn pdf(op: &str, a: &Value) -> Out {
    use crate::pdf::{self as p, Control};
    use std::sync::atomic::AtomicBool;
    let a = a.clone();
    let op = op.to_string();
    blocking(move || {
        let cancel = AtomicBool::new(false);
        let control = Control { cancel: &cancel, progress: &|_, _| {} };
        let overwrite = a["overwrite"].as_bool().unwrap_or(false);
        match op.as_str() {
            "inspect" => to_json(p::inspect(Path::new(s(&a, "path")?))),
            "compress" => {
                let input = PathBuf::from(s(&a, "path")?);
                let preset: p::Preset = serde_json::from_value(a["preset"].clone()).unwrap_or(p::Preset::Balanced);
                let before = std::fs::metadata(&input).map(|m| m.len()).unwrap_or(0);
                let bytes = p::files::read_pdf_bytes(&input)?;
                let (out, stats) = p::compress_bytes(bytes, preset, &control)?;
                let target = p::unique_path(&out_path(&a, &input, "-small"));
                p::files::write_atomic(&out, &target)?;
                Ok(json!({ "path": target, "before": before, "after": out.len(), "images": stats.images, "streams": stats.streams }))
            }
            "images" => {
                let paths: Vec<PathBuf> = parse::<Vec<String>>(&a["paths"])?.into_iter().map(PathBuf::from).collect();
                let layout: p::ImageLayout = serde_json::from_value(json!({ "size": a["size"].as_str().unwrap_or("fit"), "margin": a["margin"].as_bool().unwrap_or(false) }))
                    .map_err(|e| Failure::new("bad_args", e.to_string()))?;
                let doc = p::images_to_pdf(&p::expand_images(&paths), layout, &control)?;
                let first = paths.first().cloned().unwrap_or_else(|| PathBuf::from("images"));
                let (path, size) = p::save(&doc, &out_path(&a, &first, ""), overwrite)?;
                Ok(json!({ "path": path, "bytes": size }))
            }
            // every page of each file, in the order given
            "merge" => {
                let sources: Vec<PathBuf> = parse::<Vec<String>>(&a["sources"])?.into_iter().map(PathBuf::from).collect();
                if sources.len() < 2 {
                    return Err(Failure::new("bad_args", "choose at least two PDFs to merge"));
                }
                let mut specs = Vec::new();
                for (i, src) in sources.iter().enumerate() {
                    let pages = p::inspect(src).pages;
                    if pages == 0 {
                        return Err(Failure::new("bad_args", format!("{} has no pages that can be read", src.display())));
                    }
                    specs.extend((0..pages).map(|page| p::PageSpec::Page { source: i, page, rotate: 0 }));
                }
                let target = p::unique_path(&out_path(&a, &sources[0], "-merged"));
                let written = p::write_outputs(&sources, &[(target, specs)], overwrite)?;
                Ok(json!(written.into_iter().map(|(path, bytes)| json!({ "path": path, "bytes": bytes })).collect::<Vec<_>>()))
            }
            // the pages "1-3, 5" (counted from 1) of one file, optionally turned
            "pages" => {
                let src = PathBuf::from(s(&a, "path")?);
                let total = p::inspect(&src).pages;
                let picked = page_ranges(s(&a, "ranges")?, total)?;
                let rotate = a["rotate"].as_i64().unwrap_or(0);
                let specs: Vec<p::PageSpec> = picked.into_iter().map(|page| p::PageSpec::Page { source: 0, page, rotate }).collect();
                let target = p::unique_path(&out_path(&a, &src, "-pages"));
                let written = p::write_outputs(std::slice::from_ref(&src), &[(target, specs)], overwrite)?;
                Ok(json!(written.into_iter().map(|(path, bytes)| json!({ "path": path, "bytes": bytes })).collect::<Vec<_>>()))
            }
            "organize" => {
                let sources: Vec<PathBuf> = parse::<Vec<String>>(&a["sources"])?.into_iter().map(PathBuf::from).collect();
                let outputs: Vec<(PathBuf, Vec<p::PageSpec>)> = a["outputs"]
                    .as_array()
                    .ok_or_else(|| Failure::new("bad_args", "missing \"outputs\""))?
                    .iter()
                    .map(|o| Ok((PathBuf::from(s(o, "path")?), parse::<Vec<p::PageSpec>>(&o["pages"])?)))
                    .collect::<Result<_, Failure>>()?;
                let written = p::write_outputs(&sources, &outputs, overwrite)?;
                Ok(json!(written.into_iter().map(|(path, bytes)| json!({ "path": path, "bytes": bytes })).collect::<Vec<_>>()))
            }
            _ => Err(unknown("pdf", &op)),
        }
    })
    .await
}

/// "1-3, 5, 8-" (pages counted from 1, an open end runs to the last page) → 0-based page numbers in order
fn page_ranges(text: &str, total: usize) -> Result<Vec<usize>, Failure> {
    let bad = |part: &str| Failure::new("bad_args", format!("\"{part}\" is not a page or a range like 2-5 (the file has {total} pages)"));
    let mut out = Vec::new();
    for part in text.split([',', ';', ' ']).map(str::trim).filter(|p| !p.is_empty()) {
        let num = |x: &str, open: usize| -> Result<usize, Failure> {
            if x.is_empty() {
                return Ok(open);
            }
            x.parse::<usize>().ok().filter(|n| *n >= 1 && *n <= total).ok_or_else(|| bad(part))
        };
        let (from, to) = match part.split_once('-') {
            Some((x, y)) => (num(x.trim(), 1)?, num(y.trim(), total)?),
            None => {
                let n = num(part, 0)?;
                (n, n)
            }
        };
        if from == 0 || from > to {
            return Err(bad(part));
        }
        out.extend(from - 1..to);
    }
    if out.is_empty() {
        return Err(Failure::new("bad_args", "type the pages to keep, like 1-3, 5"));
    }
    Ok(out)
}

async fn motion(op: &str, a: &Value) -> Out {
    use crate::motion as m;
    match op {
        "lottie" => {
            let path = PathBuf::from(s(a, "path")?);
            blocking(move || {
                if path.extension().is_some_and(|e| e.eq_ignore_ascii_case("lottie")) {
                    let bytes = std::fs::read(&path).map_err(|e| e.to_string())?;
                    to_json(m::read_dotlottie_bytes(&bytes)?)
                } else {
                    to_json(m::read_lottie(&path)?)
                }
            })
            .await
        }
        "timeline" => Ok(m::validate_timeline(s(a, "json")?)?),
        _ => Err(unknown("motion", op)),
    }
}

async fn board(op: &str, a: &Value) -> Out {
    use crate::board::store;
    let dir = data_dir()?.join("boards");
    let a = a.clone();
    let op = op.to_string();
    blocking(move || {
        store::ensure_dir(&dir)?;
        let path = || -> Result<PathBuf, Failure> { Ok(store::resolve(&dir, Path::new(s(&a, "path")?))?) };
        match op.as_str() {
            "list" => to_json(store::list(&dir)?),
            "create" => to_json(store::create(&dir, a["name"].as_str(), "Board")?),
            "read" => Ok(json!({ "scene": store::read(&path()?)? })),
            "save" => to_json(store::save(&path()?, s(&a, "contents")?)?),
            "rename" => to_json(store::rename(&dir, &path()?, s(&a, "name")?)?),
            "duplicate" => to_json(store::duplicate(&dir, &path()?, "copy")?),
            "delete" => to_json(store::delete(&dir, &path()?, false)?),
            _ => Err(unknown("board", &op)),
        }
    })
    .await
}

fn connection(a: &Value) -> Result<Connection, Failure> {
    let c = &a["connection"];
    let protocol: Protocol = serde_json::from_value(c["protocol"].clone()).map_err(|_| Failure::new("bad_args", "protocol must be ftp, ftps or sftp"))?;
    let host = s(c, "host")?.trim().to_string();
    if host.is_empty() {
        return Err(Failure::new("bad_args", "type the server address"));
    }
    let auth = match (c["password"].as_str(), c["keyPath"].as_str()) {
        (_, Some(k)) if !k.is_empty() => Auth::Key { path: PathBuf::from(k), passphrase: c["passphrase"].as_str().map(str::to_string) },
        (Some(p), _) if !p.is_empty() => Auth::Password(p.to_string()),
        _ => Auth::Anonymous,
    };
    Ok(Connection {
        protocol,
        port: c["port"].as_u64().and_then(|p| u16::try_from(p).ok()).filter(|p| *p > 0).unwrap_or(protocol.default_port()),
        host,
        user: c["user"].as_str().filter(|u| !u.is_empty()).unwrap_or("anonymous").to_string(),
        auth,
        saved: false,
        known_hosts: data_dir()?.join("transfer-known-hosts"),
    })
}

enum Remote {
    Ftp(transfer::ftp::Session),
    Sftp(transfer::sftp::Session),
}

macro_rules! each {
    ($r:expr, $s:ident => $e:expr) => {
        match $r {
            Remote::Ftp($s) => $e,
            Remote::Sftp($s) => $e,
        }
    };
}

async fn transfer_op(op: &str, a: &Value) -> Out {
    use transfer::{listing, paths};
    let conn = connection(a)?;
    let mut remote = match conn.protocol {
        Protocol::Sftp => Remote::Sftp(transfer::sftp::Session::open(&conn).await?),
        _ => Remote::Ftp(transfer::ftp::Session::open(&conn).await?),
    };
    let result: Out = async {
        let rpath = |k: &str| -> Result<String, Failure> { Ok(paths::normalize(s(a, k)?)?) };
        match op {
            "list" => {
                let path = match a["path"].as_str() {
                    Some(p) if !p.is_empty() => paths::normalize(p)?,
                    _ => each!(&mut remote, r => r.home().await?),
                };
                let (entries, skipped) = each!(&mut remote, r => r.read_dir(&path).await?);
                to_json(listing::build(&path, entries, skipped, a["limit"].as_u64().map(|l| l as usize)))
            }
            "download" => {
                let path = rpath("path")?;
                let target = paths::local_target(Path::new(s(a, "saveTo")?), &path)?;
                let mut file = tokio::fs::File::create(&target).await.map_err(|e| Failure::new("io", e.to_string()))?;
                let bytes = each!(&mut remote, r => r.download(&path, &mut file, &target, &|_| {}).await?);
                Ok(json!({ "path": target, "bytes": bytes }))
            }
            "upload" => {
                let local = PathBuf::from(s(a, "local")?);
                // "remote" is the folder on the server (the form says so): the file keeps its own name inside it
                let folder = rpath("remote")?;
                let dest = paths::upload_target(&format!("{}/", folder.trim_end_matches('/')), &local)?;
                let mut file = tokio::fs::File::open(&local).await.map_err(|e| Failure::new("io", e.to_string()))?;
                let bytes = each!(&mut remote, r => r.upload(&dest, &mut file, &local, &|_| {}).await?);
                Ok(json!({ "path": dest, "bytes": bytes }))
            }
            "mkdir" => {
                let p = rpath("path")?;
                each!(&mut remote, r => r.mkdir(&p).await?);
                Ok(json!({ "path": p }))
            }
            "rename" => {
                let (from, to) = (rpath("from")?, rpath("to")?);
                each!(&mut remote, r => r.rename(&from, &to).await?);
                Ok(json!({ "from": from, "to": to }))
            }
            "remove" => {
                let p = rpath("path")?;
                if a["dir"].as_bool().unwrap_or(false) {
                    each!(&mut remote, r => r.remove_dir(&p).await?);
                } else {
                    each!(&mut remote, r => r.remove_file(&p).await?);
                }
                Ok(json!({ "path": p }))
            }
            _ => Err(unknown("transfer", op)),
        }
    }
    .await;
    each!(remote, r => r.close().await);
    result
}

async fn research(op: &str, a: &Value) -> Out {
    use crate::research::{catalog, client};
    Ok(match op {
        "key_status" => crate::research::research_key_status().await?,
        "key_set" => crate::research::research_key_set(s(a, "key")?.to_string()).await?,
        "key_clear" => crate::research::research_key_clear().await?,
        "platforms" => json!(catalog::platforms()),
        "search" => json!(catalog::search(a["platform"].as_str(), a["query"].as_str())),
        "call" => {
            let body = client::get(s(a, "endpoint")?, a["params"].clone()).await?;
            let preview = client::preview(&body, a["maxChars"].as_u64().unwrap_or(20_000) as usize);
            json!({ "body": body, "preview": preview.text, "truncated": preview.truncated })
        }
        "usage" => client::usage(50),
        _ => return Err(unknown("research", op)),
    })
}

async fn read(op: &str, a: &Value) -> Out {
    use crate::books::{self, gutendex, openlibrary, standardebooks};
    let c = books::client();
    match op {
        "books" => {
            let q = opt(a, "query");
            let page = a["page"].as_u64().unwrap_or(1).max(1) as u32;
            let lang = opt(a, "language");
            let p = match opt(a, "source") {
                "openlibrary" => openlibrary::search(&c, &openlibrary::search_url(q, lang, "everything", page), page).await?,
                "standardebooks" => standardebooks::browse(&c, q, a["cursor"].as_str()).await?,
                _ => {
                    let url = a["cursor"].as_str().map(str::to_string).unwrap_or_else(|| gutendex::search_url(q, lang, "", "popular"));
                    let cache = data_dir()?.join("gutenberg-catalog.csv");
                    gutendex::search_or_catalog(&c, &url, q, lang, &cache).await?
                }
            };
            to_json(p)
        }
        "opds" => {
            let url = s(a, "url")?;
            let u = url::Url::parse(url).map_err(|e| Failure::new("bad_args", e.to_string()))?;
            if !matches!(u.scheme(), "http" | "https") {
                return Err(Failure::new("bad_args", "only http and https catalogs"));
            }
            let body = get_text(url).await?;
            to_json(crate::read::opds::parse(&body, url)?)
        }
        _ => Err(unknown("read", op)),
    }
}

async fn video(op: &str, a: &Value) -> Out {
    use crate::video::{m3u, subs};
    match op {
        "m3u" => {
            let text = match a["url"].as_str() {
                Some(u) if !u.is_empty() => get_text(u).await?,
                _ => s(a, "text")?.to_string(),
            };
            let list = m3u::parse(&text);
            let mut groups: Vec<String> = list.entries.iter().filter_map(|e| e.group.clone()).collect();
            groups.sort();
            groups.dedup();
            Ok(json!({ "entries": list.entries, "epg": list.epg_urls, "groups": groups }))
        }
        "subtitles" => {
            let cues = subs::parse_auto(s(a, "text")?.as_bytes());
            let shift = a["offsetMs"].as_i64().unwrap_or(0);
            Ok(json!({ "cues": cues.len(), "vtt": subs::to_vtt(&cues, shift), "items": cues }))
        }
        _ => Err(unknown("video", op)),
    }
}

async fn photos(op: &str, a: &Value) -> Out {
    use crate::similar;
    match op {
        "duplicates" => {
            // either pictures already described by the caller ("items") or plain file paths ("paths") read here
            let given: Vec<similar::Hashed> = if a["items"].is_null() { Vec::new() } else { parse(&a["items"])? };
            let paths: Vec<String> = if a["paths"].is_null() { Vec::new() } else { parse(&a["paths"])? };
            let dist = a["distance"].as_u64().map(|d| (d as u32).min(similar::MAX_DISTANCE)).unwrap_or(similar::DEFAULT_DISTANCE);
            blocking(move || {
                let mut items = given;
                let mut unreadable = Vec::new();
                for p in paths {
                    match similar::describe(Path::new(&p)) {
                        Ok(h) => items.push(h),
                        Err(e) => unreadable.push(json!({ "path": p, "error": e })),
                    }
                }
                similar::fill_content(&mut items);
                Ok(json!({ "groups": similar::group(&items, dist), "checked": items.len(), "unreadable": unreadable }))
            })
            .await
        }
        _ => Err(unknown("photos", op)),
    }
}

const ICONIFY: &str = "https://api.iconify.design";

async fn icons(op: &str, a: &Value) -> Out {
    use crate::icons::api;
    match op {
        "collections" => to_json(api::parse_collections(&get_text(&api::collections_url(ICONIFY)).await?)?),
        "search" => {
            let prefixes: Vec<String> = serde_json::from_value(a["prefixes"].clone()).unwrap_or_default();
            let url = api::search_url(ICONIFY, s(a, "query")?, a["limit"].as_u64().unwrap_or(64) as u32, &prefixes, a["start"].as_u64().unwrap_or(0) as u32)?;
            let (names, more) = api::parse_search(&get_text(&url).await?)?;
            Ok(json!({ "icons": names, "more": more }))
        }
        "icons" => {
            let prefix = s(a, "prefix")?;
            let names: Vec<String> = parse(&a["names"])?;
            let mut out = Vec::new();
            for url in api::icons_urls(ICONIFY, prefix, &names)? {
                out.extend(api::parse_icons(&get_text(&url).await?, &names)?);
            }
            to_json(out)
        }
        _ => Err(unknown("icons", op)),
    }
}

async fn fonts(op: &str, a: &Value) -> Out {
    use crate::fonts::catalog;
    match op {
        "list" => {
            let mut list = catalog::list(a["refresh"].as_bool().unwrap_or(false)).await?;
            let q = opt(a, "query").to_lowercase();
            if !q.is_empty() {
                list.retain(|f| serde_json::to_string(f).is_ok_and(|j| j.to_lowercase().contains(&q)));
            }
            let total = list.len();
            list.truncate(a["limit"].as_u64().unwrap_or(200) as usize);
            Ok(json!({ "total": total, "fonts": list }))
        }
        "details" => to_json(catalog::details(s(a, "id")?).await?),
        _ => Err(unknown("fonts", op)),
    }
}

async fn palette(op: &str, a: &Value) -> Out {
    match op {
        "extract" => {
            let path = PathBuf::from(s(a, "path")?);
            let n = a["count"].as_u64().unwrap_or(6).clamp(2, 12) as usize;
            blocking(move || to_json(crate::palette_extract::extract::extract_from_path(&path, n)?)).await
        }
        _ => Ok(crate::palette::run(op, a)?),
    }
}

fn music(op: &str, a: &Value) -> Out {
    match op {
        "lyrics" => {
            let l = crate::lrc::parse(s(a, "text")?);
            let cur = a["ms"].as_u64().and_then(|ms| crate::lrc::current(&l, ms));
            Ok(json!({ "lyrics": l, "current": cur }))
        }
        _ => Err(unknown("music", op)),
    }
}

async fn wash(op: &str, a: &Value) -> Out {
    use crate::storage;
    match op {
        "scan" => {
            let root = PathBuf::from(s(a, "path")?);
            let opts = storage::Options { old_days: a["oldDays"].as_u64().unwrap_or(180), top: a["top"].as_u64().unwrap_or(30) as usize, ..Default::default() };
            blocking(move || to_json(storage::scan(&root, &opts, std::time::SystemTime::now())?)).await
        }
        _ => Err(unknown("washmybelly", op)),
    }
}

async fn league(op: &str, a: &Value) -> Out {
    use crate::league as l;
    if !matches!(op, "champions" | "champion") {
        return Err(unknown("league", op));
    }
    let locale = a["locale"].as_str().filter(|x| l::valid_locale(x)).unwrap_or("en_US");
    let version = match a["version"].as_str() {
        Some(v) if !v.is_empty() && v.chars().all(|c| c.is_ascii_digit() || c == '.') => v.to_string(),
        _ => l::latest(&get_json(&l::versions_url()).await?)?,
    };
    match op {
        "champions" => Ok(json!({ "version": version, "champions": l::champions(&get_json(&l::champions_url(&version, locale)).await?, &version) })),
        "champion" => {
            let id = s(a, "id")?;
            if !l::valid_id(id) {
                return Err(Failure::new("bad_args", "not a champion id"));
            }
            let body = get_json(&l::champion_url(&version, locale, id)).await?;
            Ok(l::champion(&body, id, a["haste"].as_f64().unwrap_or(0.0))?)
        }
        _ => Err(unknown("league", op)),
    }
}

async fn components(op: &str, a: &Value) -> Out {
    use crate::components as c;
    match op {
        "list" => Ok(json!(c::list(&get_json(&c::index_url()).await?, a["type"].as_str()))),
        "item" => Ok(c::item(&get_json(&c::item_url(a["style"].as_str().unwrap_or("new-york-v4"), s(a, "name")?)?).await?)?),
        _ => Err(unknown("components", op)),
    }
}

fn study(op: &str, a: &Value) -> Out {
    use crate::study as st;
    let today = a["today"].as_i64().unwrap_or_else(|| chrono::Utc::now().timestamp().div_euclid(86_400));
    match op {
        "import" => {
            let (cards, skipped) = st::import(s(a, "text")?);
            Ok(json!({ "cards": cards, "skipped": skipped }))
        }
        "review" => {
            let card: st::Card = parse(&a["card"])?;
            to_json(st::review(&card, a["grade"].as_u64().unwrap_or(4).min(5) as u8, today))
        }
        "quiz" => {
            let cards: Vec<st::Card> = parse(&a["cards"])?;
            let seed = a["seed"].as_u64().unwrap_or_else(|| chrono::Utc::now().timestamp_millis() as u64);
            to_json(st::quiz(&cards, a["count"].as_u64().unwrap_or(10) as usize, seed))
        }
        "due" => {
            let cards: Vec<st::Card> = parse(&a["cards"])?;
            Ok(json!(st::due(&cards, today)))
        }
        _ => Err(unknown("study", op)),
    }
}

async fn cite(op: &str, a: &Value) -> Out {
    use crate::cite as c;
    match op {
        "doi" => {
            let doi = c::doi_of(s(a, "doi")?).ok_or_else(|| Failure::new("bad_args", "this does not look like a DOI (they start with 10.)"))?;
            let body = get_json(&c::crossref_url(&doi)).await?;
            Ok(c::all(&c::from_crossref(&body)?))
        }
        "format" => Ok(c::all(&parse::<c::Work>(&a["work"])?)),
        _ => Err(unknown("cite", op)),
    }
}

fn table(op: &str, a: &Value) -> Out {
    use crate::table as t;
    let mut tab = t::parse(s(a, "text")?, a["header"].as_bool().unwrap_or(true))?;
    let col = |k: &str| -> Result<usize, Failure> { Ok(t::column(&tab, s(a, k)?)?) };
    let preview = |tab: &t::Table| json!({ "headers": tab.headers, "rows": tab.rows.iter().take(200).collect::<Vec<_>>(), "total": tab.rows.len(), "truncated": tab.truncated });
    match op {
        "describe" => Ok(json!({ "columns": t::describe(&tab), "table": preview(&tab) })),
        "filter" => {
            let f = t::filter(&tab, col("column")?, s(a, "op")?, opt(a, "value"))?;
            Ok(json!({ "table": preview(&f), "csv": t::to_csv(&f)? }))
        }
        "sort" => {
            let c = col("column")?;
            t::sort(&mut tab, c, a["desc"].as_bool().unwrap_or(false));
            Ok(json!({ "table": preview(&tab), "csv": t::to_csv(&tab)? }))
        }
        "group" => {
            let v = match a["value"].as_str() {
                Some(_) => Some(col("value")?),
                None => None,
            };
            Ok(json!(t::group(&tab, col("column")?, v)))
        }
        "histogram" => Ok(t::histogram(&tab, col("column")?, a["bins"].as_u64().unwrap_or(10) as usize)),
        _ => Err(unknown("table", op)),
    }
}

fn text(op: &str, a: &Value) -> Out {
    match op {
        "analyze" => Ok(crate::text::analyze(s(a, "text")?, a["wpm"].as_u64().unwrap_or(200) as usize)),
        "case" => Ok(json!({ "text": crate::text::case(s(a, "text")?, s(a, "style")?)? })),
        _ => Err(unknown("text", op)),
    }
}

async fn cutout(op: &str, a: &Value) -> Out {
    if op != "cut" {
        return Err(unknown("cutout", op));
    }
    let input = PathBuf::from(s(a, "path")?);
    let out = a["out"].as_str().filter(|o| !o.is_empty()).map(PathBuf::from);
    let opts = crate::cutout::options(a)?;
    blocking(move || {
        let (path, info) = crate::cutout::cut_file(&input, out.as_deref(), &opts)?;
        let mut v = serde_json::to_value(info).map_err(|e| e.to_string())?;
        v["path"] = json!(path);
        Ok(v)
    })
    .await
}

fn qr(op: &str, a: &Value) -> Out {
    use crate::qr as q;
    if op != "make" {
        return Err(unknown("qr", op));
    }
    let payload = match opt(a, "kind") {
        "wifi" => q::wifi(s(a, "ssid")?, opt(a, "password"), opt(a, "security"), a["hidden"].as_bool().unwrap_or(false)),
        "contact" => q::vcard(s(a, "name")?, opt(a, "phone"), opt(a, "email"), opt(a, "org")),
        _ => s(a, "text")?.to_string(),
    };
    let mut out = q::make(&payload, a["level"].as_str().unwrap_or("M"))?;
    out["payload"] = json!(payload);
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    async fn call(tool: &str, op: &str, args: Value) -> Value {
        serde_json::from_str(&run(tool, op, &args.to_string()).await).unwrap()
    }

    #[tokio::test]
    async fn envelope_for_success_and_failure() {
        let ok = call("text", "case", json!({"text": "a b", "style": "upper"})).await;
        assert_eq!(ok, json!({"ok": true, "data": {"text": "A B"}}));
        let bad = call("nope", "x", json!({})).await;
        assert_eq!(bad["ok"], false);
        assert_eq!(bad["error"]["code"], "unknown_tool");
        let missing = call("text", "case", json!({})).await;
        assert_eq!(missing["error"]["code"], "bad_args");
        let parsed: Value = serde_json::from_str(&run("qr", "make", "{not json").await).unwrap();
        assert_eq!(parsed["error"]["code"], "bad_args");
        assert_eq!(call("study", "nope", json!({})).await["error"]["code"], "unknown_op");
    }

    #[tokio::test]
    async fn every_listed_tool_is_dispatched() {
        let list = call("tools", "", json!({})).await;
        let tools = list["data"].as_array().unwrap();
        assert_eq!(tools.len(), TOOLS.len());
        for (id, _, _) in TOOLS {
            let r = call(id, "__no_such_op__", json!({})).await;
            assert_ne!(r["error"]["code"], "unknown_tool", "{id}");
        }
    }

    #[tokio::test]
    async fn offline_tools_work_end_to_end() {
        let conv = call("converter", "data", json!({"input": "{\"b\":1,\"a\":[1,2]}", "from": "json", "to": "yaml", "sortKeys": true})).await;
        assert_eq!(conv["ok"], true, "{conv}");
        assert!(conv["data"]["output"].as_str().unwrap().starts_with("a:"));
        let util = call("devtools", "util", json!({"op": "base64_encode", "args": {"text": "hi"}})).await;
        assert!(util["ok"] == true || util["error"]["code"] != "unknown_op", "{util}");
        let kit = call("branding", "kit", json!({"name": "Toko", "color": "#0a7"})).await;
        assert_eq!(kit["data"]["id"], "toko", "{kit}");
        assert_eq!(call("branding", "nope", json!({})).await["error"]["code"], "unknown_op");
        let pal = call("palette", "contrast", json!({"fg": "#000", "bg": "#fff"})).await;
        assert_eq!(pal["data"]["ratio"], 21.0);
        let quiz = call("study", "quiz", json!({"cards": [{"front": "a", "back": "1"}, {"front": "b", "back": "2"}], "count": 2, "seed": 3})).await;
        assert_eq!(quiz["data"].as_array().unwrap().len(), 2);
        let card = call("study", "review", json!({"card": {"front": "a", "back": "1"}, "grade": 5, "today": 10})).await;
        assert_eq!(card["data"]["dueDay"], 11);
        let t = call("table", "group", json!({"text": "k,v\na,1\na,2\nb,5", "column": "k", "value": "v"})).await;
        assert_eq!(t["data"][0]["key"], "b");
        let c = call("cite", "format", json!({"work": {"kind": "book", "title": "T", "authors": [["Doe", "Jane"]], "year": 2020, "publisher": "P"}})).await;
        assert_eq!(c["data"]["apa"], "Doe, J. (2020). T. P.");
        let q = call("qr", "make", json!({"kind": "wifi", "ssid": "x", "password": "y"})).await;
        assert_eq!(q["data"]["payload"], "WIFI:T:WPA;S:x;P:y;;");
        let l = call("music", "lyrics", json!({"text": "[00:01.00]a\n[00:03.00]b", "ms": 2000})).await;
        assert_eq!(l["data"]["current"], 0);
        let v = call("video", "m3u", json!({"text": "#EXTM3U\n#EXTINF:-1 group-title=\"News\",One\nhttp://x/1.m3u8"})).await;
        assert_eq!(v["data"]["groups"], json!(["News"]));
        let s = call("video", "subtitles", json!({"text": "1\n00:00:01,000 --> 00:00:02,000\nHi\n", "offsetMs": 500})).await;
        assert!(s["data"]["vtt"].as_str().unwrap().contains("00:00:01.500"));
        let tx = call("text", "analyze", json!({"text": "#a b"})).await;
        assert_eq!(tx["data"]["hashtags"], json!(["#a"]));
        assert_eq!(call("research", "platforms", json!({})).await["ok"], true);
        let bad_conn = call("transfer", "list", json!({"connection": {"protocol": "gopher", "host": "x"}})).await;
        assert_eq!(bad_conn["error"]["code"], "bad_args");
    }

    #[test]
    fn page_ranges_count_from_one() {
        assert_eq!(page_ranges("1-3, 5", 6).unwrap(), vec![0, 1, 2, 4]);
        assert_eq!(page_ranges("5-", 6).unwrap(), vec![4, 5]);
        assert_eq!(page_ranges("-2;6", 6).unwrap(), vec![0, 1, 5]);
        assert_eq!(page_ranges("2", 2).unwrap(), vec![1]);
        for bad in ["0", "7", "3-1", "x", "", "1-9"] {
            assert!(page_ranges(bad, 6).is_err(), "{bad}");
        }
    }

    #[tokio::test]
    async fn file_tools_work_end_to_end() {
        let _g = crate::shim::test_lock().await;
        let dir = tempfile::tempdir().unwrap();
        crate::shim::configure(Some(dir.path().to_path_buf()), None);
        let made = call("board", "create", json!({"name": "Ide konten"})).await;
        assert_eq!(made["ok"], true, "{made}");
        let list = call("board", "list", json!({})).await;
        assert_eq!(list["data"].as_array().unwrap().len(), 1);
        std::fs::write(dir.path().join("a.txt"), b"same").unwrap();
        std::fs::write(dir.path().join("b.txt"), b"same").unwrap();
        let scan = call("washmybelly", "scan", json!({"path": dir.path()})).await;
        assert_eq!(scan["data"]["duplicates"].as_array().unwrap().len(), 1, "{scan}");
        let img = image::RgbImage::from_fn(8, 8, |x, _| if x < 4 { image::Rgb([255, 0, 0]) } else { image::Rgb([0, 0, 255]) });
        let png = dir.path().join("p.png");
        img.save(&png).unwrap();
        let pal = call("palette", "extract", json!({"path": png, "count": 2})).await;
        assert_eq!(pal["ok"], true, "{pal}");
        let pdf = call("pdf", "images", json!({"paths": [png], "size": "a4"})).await;
        assert_eq!(pdf["ok"], true, "{pdf}");
        let info = call("pdf", "inspect", json!({"path": pdf["data"]["path"]})).await;
        assert_eq!(info["data"]["pages"], 1);
        let small = call("pdf", "compress", json!({"path": pdf["data"]["path"], "preset": "strong"})).await;
        assert_eq!(small["ok"], true, "{small}");
        let one = pdf["data"]["path"].clone();
        let merged = call("pdf", "merge", json!({"sources": [one, one]})).await;
        let merged_path = merged["data"][0]["path"].clone();
        assert_eq!(call("pdf", "inspect", json!({"path": merged_path})).await["data"]["pages"], 2, "{merged}");
        let picked = call("pdf", "pages", json!({"path": merged_path, "ranges": "2", "rotate": 90})).await;
        assert_eq!(call("pdf", "inspect", json!({"path": picked["data"][0]["path"]})).await["data"]["pages"], 1, "{picked}");
        assert_eq!(call("pdf", "merge", json!({"sources": [one]})).await["error"]["code"], "bad_args");
        let cut = call("cutout", "cut", json!({"path": png, "background": "#ff0000", "trim": true})).await;
        assert_eq!(cut["data"]["width"], 4, "{cut}");
        assert!(std::path::Path::new(cut["data"]["path"].as_str().unwrap()).is_file());
        let copy = dir.path().join("q.png");
        std::fs::copy(&png, &copy).unwrap();
        let dups = call("photos", "duplicates", json!({"paths": [png, copy, dir.path().join("gone.png")]})).await;
        assert_eq!(dups["data"]["checked"], 2, "{dups}");
        assert_eq!(dups["data"]["groups"][0]["kind"], "exact");
        assert_eq!(dups["data"]["unreadable"].as_array().unwrap().len(), 1);
        crate::shim::configure(None, None);
        assert_eq!(call("board", "list", json!({})).await["error"]["code"], "not_ready");
    }
}
