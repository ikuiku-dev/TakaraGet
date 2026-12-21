use std::cmp::Ordering;
use std::collections::HashMap;
use std::io::Read;
use std::path::Path;

use serde::Serialize;

use serde::Deserialize;

/// 一张图：大小、尺寸、拍摄 / 修改时间、dHash（64 位感知哈希，手机端解码缩略图算好传进来）、内容哈希（BLAKE3，按需算）
#[derive(Deserialize, Clone, Debug, Default, PartialEq)]
#[serde(default, rename_all = "camelCase")]
pub struct Hashed {
    pub path: String,
    pub size: u64,
    pub width: u32,
    pub height: u32,
    pub taken_at: Option<i64>,
    pub modified_at: i64,
    pub dhash: Option<u64>,
    pub content: Option<String>,
}

pub const DEFAULT_DISTANCE: u32 = 10;
pub const MAX_DISTANCE: u32 = 16;
const FLAT_BITS: u32 = 4;

#[derive(Serialize, Clone, Copy, Debug, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum DupKind {
    Exact,
    Similar,
}

#[derive(Serialize, Clone, Debug, PartialEq)]
pub struct DupGroup {
    pub kind: DupKind,
    pub keep: String,
    pub paths: Vec<String>,
    pub bytes: u64,
}

pub fn content_hash(path: &Path) -> std::io::Result<String> {
    let mut file = std::fs::File::open(path)?;
    let mut hasher = blake3::Hasher::new();
    let mut buf = vec![0u8; 256 * 1024];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hasher.finalize().to_hex().to_string())
}

fn better(a: &Hashed, b: &Hashed) -> Ordering {
    let pixels = |h: &Hashed| u64::from(h.width) * u64::from(h.height);
    pixels(b)
        .cmp(&pixels(a))
        .then(b.size.cmp(&a.size))
        .then(
            a.taken_at
                .unwrap_or(a.modified_at)
                .cmp(&b.taken_at.unwrap_or(b.modified_at)),
        )
        .then(a.path.len().cmp(&b.path.len()))
        .then(a.path.cmp(&b.path))
}

fn informative(hash: u64) -> bool {
    let ones = hash.count_ones();
    (FLAT_BITS..=64 - FLAT_BITS).contains(&ones)
}

struct BkTree {
    nodes: Vec<(u64, usize, HashMap<u32, usize>)>,
}

impl BkTree {
    fn new() -> BkTree {
        BkTree { nodes: Vec::new() }
    }

    fn insert(&mut self, hash: u64, item: usize) {
        if self.nodes.is_empty() {
            self.nodes.push((hash, item, HashMap::new()));
            return;
        }
        let mut at = 0;
        loop {
            let d = (self.nodes[at].0 ^ hash).count_ones();
            match self.nodes[at].2.get(&d) {
                Some(&child) => at = child,
                None => {
                    let id = self.nodes.len();
                    self.nodes.push((hash, item, HashMap::new()));
                    self.nodes[at].2.insert(d, id);
                    return;
                }
            }
        }
    }

    fn within(&self, hash: u64, max: u32, out: &mut Vec<usize>) {
        if self.nodes.is_empty() {
            return;
        }
        let mut stack = vec![0usize];
        while let Some(at) = stack.pop() {
            let (h, item, children) = &self.nodes[at];
            let d = (h ^ hash).count_ones();
            if d <= max {
                out.push(*item);
            }
            let lo = d.saturating_sub(max);
            let hi = d + max;
            stack.extend(
                children
                    .iter()
                    .filter(|(k, _)| (lo..=hi).contains(*k))
                    .map(|(_, v)| *v),
            );
        }
    }
}

/// Reads one picture for the duplicate finder: size, dimensions, modified time and a 64-bit dHash
/// (9×8 greyscale thumbnail, one bit per neighbour pair). Content hashes are filled later, only for equal sizes.
pub fn describe(path: &Path) -> Result<Hashed, String> {
    let meta = std::fs::metadata(path).map_err(|e| format!("{}: {e}", path.display()))?;
    let img = crate::palette_extract::extract::decode(path)?;
    let modified_at = meta
        .modified()
        .ok()
        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    Ok(Hashed {
        path: path.to_string_lossy().into_owned(),
        size: meta.len(),
        width: img.width(),
        height: img.height(),
        taken_at: None,
        modified_at,
        dhash: Some(dhash(&img)),
        content: None,
    })
}

pub fn dhash(img: &image::DynamicImage) -> u64 {
    let g = img.resize_exact(9, 8, image::imageops::FilterType::Triangle).to_luma8();
    let mut bits = 0u64;
    for y in 0..8 {
        for x in 0..8 {
            bits <<= 1;
            if g.get_pixel(x, y)[0] > g.get_pixel(x + 1, y)[0] {
                bits |= 1;
            }
        }
    }
    bits
}

pub fn fill_content(items: &mut [Hashed]) {
    let mut by_size: HashMap<u64, usize> = HashMap::new();
    for h in items.iter() {
        *by_size.entry(h.size).or_default() += 1;
    }
    for h in items.iter_mut() {
        if h.content.is_some() || by_size.get(&h.size).copied().unwrap_or(0) < 2 {
            continue;
        }
        if let Ok(c) = content_hash(Path::new(&h.path)) {
            h.content = Some(c);
        }
    }
}

pub fn group(items: &[Hashed], max_distance: u32) -> Vec<DupGroup> {
    let max_distance = max_distance.min(MAX_DISTANCE);
    let mut order: Vec<usize> = (0..items.len()).collect();
    order.sort_by(|&a, &b| better(&items[a], &items[b]));

    let mut rep_of: Vec<usize> = (0..items.len()).collect();
    let mut by_content: HashMap<&str, usize> = HashMap::new();
    for &i in &order {
        if let Some(c) = items[i].content.as_deref() {
            match by_content.get(c) {
                Some(&rep) => rep_of[i] = rep,
                None => {
                    by_content.insert(c, i);
                }
            }
        }
    }
    let mut members: HashMap<usize, Vec<usize>> = HashMap::new();
    for &i in &order {
        members.entry(rep_of[i]).or_default().push(i);
    }
    let reps: Vec<usize> = order.iter().copied().filter(|&i| rep_of[i] == i).collect();

    let mut tree = BkTree::new();
    for &r in &reps {
        if let Some(h) = items[r].dhash.filter(|h| informative(*h)) {
            tree.insert(h, r);
        }
    }

    let mut taken = vec![false; items.len()];
    let mut groups = Vec::new();
    let mut near = Vec::new();
    for &leader in &reps {
        if taken[leader] {
            continue;
        }
        taken[leader] = true;
        let mut cluster = vec![leader];
        if max_distance > 0 {
            if let Some(h) = items[leader].dhash.filter(|h| informative(*h)) {
                near.clear();
                tree.within(h, max_distance, &mut near);
                near.sort_by(|&a, &b| better(&items[a], &items[b]));
                for &n in &near {
                    if !taken[n] {
                        taken[n] = true;
                        cluster.push(n);
                    }
                }
            }
        }
        let paths: Vec<usize> = cluster
            .iter()
            .flat_map(|r| members.get(r).cloned().unwrap_or_default())
            .collect();
        if paths.len() < 2 {
            continue;
        }
        let kind = if cluster.len() == 1 {
            DupKind::Exact
        } else {
            DupKind::Similar
        };
        groups.push(DupGroup {
            kind,
            keep: items[leader].path.clone(),
            bytes: paths.iter().skip(1).map(|&i| items[i].size).sum(),
            paths: paths.iter().map(|&i| items[i].path.clone()).collect(),
        });
    }
    groups.sort_by(|a, b| {
        (a.kind as u8)
            .cmp(&(b.kind as u8))
            .then(b.bytes.cmp(&a.bytes))
            .then(a.keep.cmp(&b.keep))
    });
    groups
}

#[cfg(test)]
mod describe_tests {
    use super::*;
    use image::{DynamicImage, Rgb, RgbImage};

    fn gradient(flip: bool) -> DynamicImage {
        DynamicImage::ImageRgb8(RgbImage::from_fn(64, 48, |x, _| {
            let v = (x * 4) as u8;
            Rgb([if flip { 255 - v } else { v }; 3])
        }))
    }

    #[test]
    fn dhash_tells_opposite_gradients_apart() {
        assert_eq!(dhash(&gradient(false)), 0);
        assert_eq!(dhash(&gradient(true)), u64::MAX);
    }

    #[test]
    fn copies_of_one_picture_group_as_exact() {
        let dir = tempfile::tempdir().unwrap();
        let (a, b, c) = (dir.path().join("a.png"), dir.path().join("b.png"), dir.path().join("c.png"));
        gradient(false).save(&a).unwrap();
        std::fs::copy(&a, &b).unwrap();
        gradient(true).save(&c).unwrap();
        let mut items: Vec<Hashed> = [&a, &b, &c].iter().map(|p| describe(p).unwrap()).collect();
        assert_eq!((items[0].width, items[0].height), (64, 48));
        fill_content(&mut items);
        let groups = group(&items, DEFAULT_DISTANCE);
        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].kind, DupKind::Exact);
        assert_eq!(groups[0].paths.len(), 2);
        assert!(describe(&dir.path().join("none.png")).is_err());
    }
}
