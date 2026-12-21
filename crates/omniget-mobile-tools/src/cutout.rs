//! Cutout on the phone: removes a plain background (studio shots, stickers, scans, screenshots) and writes a
//! transparent PNG. The background colour is the median of the border, or the colour the user picked; every pixel
//! that is connected to the border and close to that colour (OKLab distance) becomes transparent, and the pixels
//! along the cut get a soft edge. Offline, no model download.

use std::collections::VecDeque;
use std::path::{Path, PathBuf};

use image::{DynamicImage, ImageFormat, Rgba, RgbaImage};
use serde::Serialize;

use crate::palette::{parse_hex, rgb_to_oklab, to_hex};

#[derive(Debug, Clone)]
pub struct Options {
    /// 0–100: how far from the background colour a pixel may be and still count as background
    pub tolerance: f64,
    /// a picked background colour; None = median of the border
    pub background: Option<[f64; 3]>,
    /// remove every matching pixel, not only those connected to the border (holes in letters, between fingers)
    pub everywhere: bool,
    /// crop the result to what is left
    pub trim: bool,
}

impl Default for Options {
    fn default() -> Self {
        Self { tolerance: 12.0, background: None, everywhere: false, trim: false }
    }
}

#[derive(Debug, Serialize, PartialEq)]
pub struct Cut {
    pub width: u32,
    pub height: u32,
    pub background: String,
    /// share of pixels that became transparent, 0–1
    pub removed: f64,
}

fn lab(p: &Rgba<u8>) -> [f64; 3] {
    rgb_to_oklab([p[0] as f64 / 255.0, p[1] as f64 / 255.0, p[2] as f64 / 255.0])
}

fn dist(a: [f64; 3], b: [f64; 3]) -> f64 {
    ((a[0] - b[0]).powi(2) + (a[1] - b[1]).powi(2) + (a[2] - b[2]).powi(2)).sqrt() * 100.0
}

/// median of each channel over the outermost ring of pixels
pub fn border_colour(img: &RgbaImage) -> [f64; 3] {
    let (w, h) = img.dimensions();
    let mut ch: [Vec<u8>; 3] = [Vec::new(), Vec::new(), Vec::new()];
    let mut push = |x: u32, y: u32| {
        let p = img.get_pixel(x, y);
        for (i, c) in ch.iter_mut().enumerate() {
            c.push(p[i]);
        }
    };
    for x in 0..w {
        push(x, 0);
        push(x, h - 1);
    }
    for y in 1..h.saturating_sub(1) {
        push(0, y);
        push(w - 1, y);
    }
    ch.map(|mut v| {
        v.sort_unstable();
        v[v.len() / 2] as f64 / 255.0
    })
}

/// Cuts `img` in place-free fashion and returns the new picture and what happened.
pub fn cut(img: &DynamicImage, opts: &Options) -> (RgbaImage, Cut) {
    let mut out = img.to_rgba8();
    let (w, h) = out.dimensions();
    if w == 0 || h == 0 {
        return (out, Cut { width: w, height: h, background: "#000000".into(), removed: 0.0 });
    }
    let bg = opts.background.unwrap_or_else(|| border_colour(&out));
    let bg_lab = rgb_to_oklab(bg);
    let tol = opts.tolerance.clamp(0.0, 100.0);
    let soft = tol.max(4.0);
    let idx = |x: u32, y: u32| (y * w + x) as usize;
    let d: Vec<f64> = out.pixels().map(|p| if p[3] == 0 { 0.0 } else { dist(lab(p), bg_lab) }).collect();
    let mut gone = vec![false; (w * h) as usize];
    if opts.everywhere {
        for (i, g) in gone.iter_mut().enumerate() {
            *g = d[i] <= tol;
        }
    } else {
        let mut q = VecDeque::new();
        let seed = |x: u32, y: u32, gone: &mut Vec<bool>, q: &mut VecDeque<(u32, u32)>| {
            let i = idx(x, y);
            if !gone[i] && d[i] <= tol {
                gone[i] = true;
                q.push_back((x, y));
            }
        };
        for x in 0..w {
            seed(x, 0, &mut gone, &mut q);
            seed(x, h - 1, &mut gone, &mut q);
        }
        for y in 0..h {
            seed(0, y, &mut gone, &mut q);
            seed(w - 1, y, &mut gone, &mut q);
        }
        while let Some((x, y)) = q.pop_front() {
            let next = |nx: u32, ny: u32, gone: &mut Vec<bool>, q: &mut VecDeque<(u32, u32)>| {
                let i = idx(nx, ny);
                if !gone[i] && d[i] <= tol {
                    gone[i] = true;
                    q.push_back((nx, ny));
                }
            };
            if x > 0 {
                next(x - 1, y, &mut gone, &mut q);
            }
            if x + 1 < w {
                next(x + 1, y, &mut gone, &mut q);
            }
            if y > 0 {
                next(x, y - 1, &mut gone, &mut q);
            }
            if y + 1 < h {
                next(x, y + 1, &mut gone, &mut q);
            }
        }
    }
    let mut removed = 0usize;
    for y in 0..h {
        for x in 0..w {
            let i = idx(x, y);
            if gone[i] {
                out.get_pixel_mut(x, y)[3] = 0;
                removed += 1;
                continue;
            }
            // soft edge: a kept pixel that touches the background fades with how close it is to the background colour
            let touches = (x > 0 && gone[idx(x - 1, y)])
                || (x + 1 < w && gone[idx(x + 1, y)])
                || (y > 0 && gone[idx(x, y - 1)])
                || (y + 1 < h && gone[idx(x, y + 1)]);
            if touches {
                let k = ((d[i] - tol) / soft).clamp(0.35, 1.0);
                let p = out.get_pixel_mut(x, y);
                p[3] = (p[3] as f64 * k).round() as u8;
            }
        }
    }
    let info = Cut { width: w, height: h, background: to_hex(bg), removed: removed as f64 / (w * h) as f64 };
    if opts.trim {
        if let Some(c) = trimmed(&out) {
            let (cw, ch) = (c.width(), c.height());
            return (c, Cut { width: cw, height: ch, ..info });
        }
    }
    (out, info)
}

/// the smallest box that holds every pixel that is not fully transparent; None when nothing would change
fn trimmed(img: &RgbaImage) -> Option<RgbaImage> {
    let (w, h) = img.dimensions();
    let (mut x0, mut y0, mut x1, mut y1) = (w, h, 0, 0);
    for (x, y, p) in img.enumerate_pixels() {
        if p[3] > 0 {
            x0 = x0.min(x);
            y0 = y0.min(y);
            x1 = x1.max(x);
            y1 = y1.max(y);
        }
    }
    if x0 > x1 || (x0 == 0 && y0 == 0 && x1 == w - 1 && y1 == h - 1) {
        return None;
    }
    Some(image::imageops::crop_imm(img, x0, y0, x1 - x0 + 1, y1 - y0 + 1).to_image())
}

/// reads `input`, cuts it and writes a PNG (next to the input as name-cutout.png unless `out` is given)
pub fn cut_file(input: &Path, out: Option<&Path>, opts: &Options) -> Result<(PathBuf, Cut), String> {
    let img = crate::palette_extract::extract::decode(input)?;
    let (png, info) = cut(&img, opts);
    let target = match out {
        Some(o) => o.to_path_buf(),
        None => {
            let stem = input.file_stem().and_then(|s| s.to_str()).unwrap_or("image");
            input.with_file_name(format!("{stem}-cutout.png"))
        }
    };
    png.save_with_format(&target, ImageFormat::Png).map_err(|e| format!("The PNG could not be written: {e}."))?;
    Ok((target, info))
}

pub fn options(a: &serde_json::Value) -> Result<Options, String> {
    let background = match a["background"].as_str() {
        Some(h) if !h.trim().is_empty() => Some(parse_hex(h)?),
        _ => None,
    };
    Ok(Options {
        tolerance: a["tolerance"].as_f64().unwrap_or(12.0),
        background,
        everywhere: a["everywhere"].as_bool().unwrap_or(false),
        trim: a["trim"].as_bool().unwrap_or(false),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 40×30 white picture with a red 10×10 square in the middle and a white hole inside the square
    fn sample() -> DynamicImage {
        let mut img = RgbaImage::from_pixel(40, 30, Rgba([250, 250, 250, 255]));
        for y in 10..20 {
            for x in 15..25 {
                img.put_pixel(x, y, Rgba([220, 30, 30, 255]));
            }
        }
        img.put_pixel(20, 15, Rgba([250, 250, 250, 255]));
        DynamicImage::ImageRgba8(img)
    }

    #[test]
    fn removes_the_connected_background_and_keeps_the_subject() {
        let (out, info) = cut(&sample(), &Options::default());
        assert_eq!(out.get_pixel(0, 0)[3], 0);
        assert_eq!(out.get_pixel(39, 29)[3], 0);
        assert_eq!(out.get_pixel(18, 12)[3], 255);
        // the hole is not connected to the border, so it stays
        assert_eq!(out.get_pixel(20, 15)[3], 255);
        assert_eq!(info.background, "#fafafa");
        assert!((info.removed - (1200.0 - 100.0) / 1200.0).abs() < 1e-9);
    }

    #[test]
    fn everywhere_also_clears_holes_and_trim_crops() {
        let (out, info) = cut(&sample(), &Options { everywhere: true, trim: true, ..Default::default() });
        assert_eq!((out.width(), out.height()), (10, 10));
        assert_eq!((info.width, info.height), (10, 10));
        assert_eq!(out.get_pixel(5, 5)[3], 0);
        assert_eq!(out.get_pixel(0, 0)[3], 255);
    }

    #[test]
    fn a_picked_colour_that_is_not_there_changes_nothing() {
        let opts = Options { background: Some([0.0, 0.0, 1.0]), ..Default::default() };
        let (out, info) = cut(&sample(), &opts);
        assert!(out.pixels().all(|p| p[3] == 255));
        assert_eq!(info.removed, 0.0);
        assert_eq!(info.background, "#0000ff");
    }

    #[test]
    fn writes_a_png_next_to_the_input() {
        let dir = tempfile::tempdir().unwrap();
        let input = dir.path().join("shot.png");
        sample().save(&input).unwrap();
        let (path, _) = cut_file(&input, None, &Options::default()).unwrap();
        assert_eq!(path, dir.path().join("shot-cutout.png"));
        let back = image::open(&path).unwrap().to_rgba8();
        assert_eq!(back.get_pixel(0, 0)[3], 0);
        assert!(cut_file(&dir.path().join("missing.png"), None, &Options::default()).is_err());
    }

    #[test]
    fn options_read_the_arguments() {
        let o = options(&serde_json::json!({"tolerance": 30, "background": "#00ff00", "trim": true})).unwrap();
        assert_eq!(o.tolerance, 30.0);
        assert_eq!(o.background, Some([0.0, 1.0, 0.0]));
        assert!(o.trim && !o.everywhere);
        assert!(options(&serde_json::json!({"background": "nope"})).is_err());
    }
}
