//! 存储清理（桌面端 washmybelly 的手机版）：扫描用户选的文件夹，按类型汇总、找大文件、旧文件和完全相同的文件。
//! 只读，删除交给手机端（Android 的 MediaStore / 系统确认框），这里不删任何东西。

use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime};

use serde::Serialize;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FileItem {
    pub path: String,
    pub size: u64,
    pub age_days: u64,
    pub category: &'static str,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Category {
    pub name: &'static str,
    pub files: u64,
    pub bytes: u64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DupSet {
    pub size: u64,
    pub paths: Vec<String>,
    /// 留一份能省下的字节
    pub reclaimable: u64,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Report {
    pub root: String,
    pub files: u64,
    pub bytes: u64,
    pub categories: Vec<Category>,
    pub largest: Vec<FileItem>,
    pub old: Vec<FileItem>,
    pub duplicates: Vec<DupSet>,
    pub empty_dirs: Vec<String>,
    pub skipped: u64,
    pub truncated: bool,
}

pub struct Options {
    pub top: usize,
    pub old_days: u64,
    pub max_files: u64,
}

impl Default for Options {
    fn default() -> Self {
        Self { top: 30, old_days: 180, max_files: 200_000 }
    }
}

pub fn category(path: &Path) -> &'static str {
    let ext = path.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase();
    match ext.as_str() {
        "mp4" | "mkv" | "webm" | "mov" | "avi" | "3gp" | "m4v" | "ts" => "video",
        "mp3" | "m4a" | "aac" | "flac" | "ogg" | "opus" | "wav" | "amr" => "audio",
        "jpg" | "jpeg" | "png" | "webp" | "gif" | "heic" | "heif" | "bmp" | "dng" => "image",
        "pdf" | "doc" | "docx" | "xls" | "xlsx" | "ppt" | "pptx" | "txt" | "epub" | "csv" | "odt" => "document",
        "apk" | "apks" | "xapk" | "obb" => "installer",
        "zip" | "rar" | "7z" | "tar" | "gz" | "xz" => "archive",
        "tmp" | "log" | "part" | "crdownload" | "cache" | "thumbnails" => "junk",
        _ => "other",
    }
}

fn push_top(list: &mut Vec<FileItem>, item: FileItem, top: usize, key: impl Fn(&FileItem) -> u64) {
    list.push(item);
    if list.len() > top * 2 {
        list.sort_by_key(|i| std::cmp::Reverse(key(i)));
        list.truncate(top);
    }
}

pub fn scan(root: &Path, opts: &Options, now: SystemTime) -> Result<Report, String> {
    if !root.is_dir() {
        return Err(format!("{} is not a folder", root.display()));
    }
    let mut report = Report {
        root: root.display().to_string(),
        files: 0,
        bytes: 0,
        categories: Vec::new(),
        largest: Vec::new(),
        old: Vec::new(),
        duplicates: Vec::new(),
        empty_dirs: Vec::new(),
        skipped: 0,
        truncated: false,
    };
    let mut cats: HashMap<&'static str, Category> = HashMap::new();
    let mut by_size: HashMap<u64, Vec<PathBuf>> = HashMap::new();
    let mut stack = vec![root.to_path_buf()];
    while let Some(dir) = stack.pop() {
        let Ok(read) = std::fs::read_dir(&dir) else {
            report.skipped += 1;
            continue;
        };
        let mut seen_any = false;
        for entry in read.flatten() {
            seen_any = true;
            let Ok(kind) = entry.file_type() else { continue };
            let path = entry.path();
            if kind.is_symlink() {
                continue;
            }
            if kind.is_dir() {
                stack.push(path);
                continue;
            }
            let Ok(meta) = entry.metadata() else {
                report.skipped += 1;
                continue;
            };
            if report.files >= opts.max_files {
                report.truncated = true;
                break;
            }
            let size = meta.len();
            let age = meta.modified().ok().and_then(|m| now.duration_since(m).ok()).unwrap_or(Duration::ZERO);
            let cat = category(&path);
            report.files += 1;
            report.bytes += size;
            let c = cats.entry(cat).or_insert(Category { name: cat, ..Default::default() });
            c.files += 1;
            c.bytes += size;
            if size > 0 {
                by_size.entry(size).or_default().push(path.clone());
            }
            let item = FileItem { path: path.display().to_string(), size, age_days: age.as_secs() / 86_400, category: cat };
            if item.age_days >= opts.old_days && size >= 1024 * 1024 {
                push_top(&mut report.old, item.clone(), opts.top, |i| i.size);
            }
            push_top(&mut report.largest, item, opts.top, |i| i.size);
        }
        if !seen_any && dir != root {
            report.empty_dirs.push(dir.display().to_string());
        }
        if report.truncated {
            break;
        }
    }
    for list in [&mut report.largest, &mut report.old] {
        list.sort_by_key(|i| std::cmp::Reverse(i.size));
        list.truncate(opts.top);
    }
    let mut cats: Vec<Category> = cats.into_values().collect();
    cats.sort_by_key(|c| std::cmp::Reverse(c.bytes));
    report.categories = cats;
    // 先按大小分组，再对同大小的算 blake3，避免把整盘都读一遍
    let mut dups = Vec::new();
    for (size, paths) in by_size.into_iter().filter(|(_, p)| p.len() > 1) {
        let mut by_hash: HashMap<[u8; 32], Vec<String>> = HashMap::new();
        for p in paths {
            if let Ok(bytes) = std::fs::read(&p) {
                by_hash.entry(*blake3::hash(&bytes).as_bytes()).or_default().push(p.display().to_string());
            }
        }
        for (_, mut same) in by_hash.into_iter().filter(|(_, v)| v.len() > 1) {
            same.sort();
            dups.push(DupSet { size, reclaimable: size * (same.len() as u64 - 1), paths: same });
        }
    }
    dups.sort_by_key(|d| std::cmp::Reverse(d.reclaimable));
    dups.truncate(opts.top);
    report.duplicates = dups;
    report.empty_dirs.sort();
    Ok(report)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_categories_largest_duplicates_and_empty_dirs() {
        let dir = tempfile::tempdir().unwrap();
        let r = dir.path();
        std::fs::create_dir_all(r.join("a/b")).unwrap();
        std::fs::create_dir_all(r.join("empty")).unwrap();
        std::fs::write(r.join("big.mp4"), vec![1u8; 5000]).unwrap();
        std::fs::write(r.join("a/song.mp3"), vec![2u8; 300]).unwrap();
        std::fs::write(r.join("a/b/song copy.mp3"), vec![2u8; 300]).unwrap();
        std::fs::write(r.join("a/other.mp3"), vec![3u8; 300]).unwrap();
        std::fs::write(r.join("note.txt"), b"hi").unwrap();
        let rep = scan(r, &Options::default(), SystemTime::now()).unwrap();
        assert_eq!(rep.files, 5);
        assert_eq!(rep.bytes, 5000 + 900 + 2);
        assert_eq!(rep.categories[0].name, "video");
        assert_eq!(rep.categories[1].name, "audio");
        assert_eq!(rep.categories[1].files, 3);
        assert!(rep.largest[0].path.ends_with("big.mp4"));
        assert_eq!(rep.duplicates.len(), 1);
        assert_eq!(rep.duplicates[0].paths.len(), 2);
        assert_eq!(rep.duplicates[0].reclaimable, 300);
        assert_eq!(rep.empty_dirs.len(), 1);
        assert!(rep.old.is_empty());
        let later = SystemTime::now() + Duration::from_secs(400 * 86_400);
        let opts = Options { old_days: 365, ..Default::default() };
        std::fs::write(r.join("old.zip"), vec![0u8; 2 * 1024 * 1024]).unwrap();
        let rep = scan(r, &opts, later).unwrap();
        assert_eq!(rep.old.len(), 1);
        assert_eq!(rep.old[0].category, "archive");
        assert!(scan(&r.join("note.txt"), &opts, later).is_err());
    }

    #[test]
    fn stops_at_the_file_limit() {
        let dir = tempfile::tempdir().unwrap();
        for i in 0..5 {
            std::fs::write(dir.path().join(format!("{i}.log")), b"x").unwrap();
        }
        let rep = scan(dir.path(), &Options { max_files: 3, ..Default::default() }, SystemTime::now()).unwrap();
        assert_eq!(rep.files, 3);
        assert!(rep.truncated);
        assert_eq!(rep.categories[0].name, "junk");
    }
}
