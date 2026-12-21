//! 调色板工坊（桌面端 /palette 页的计算部分；桌面端在前端算，手机端放进 Rust 好测试）：
//! sRGB ↔ OKLab ↔ OKLCH、WCAG 2 对比度、APCA Lc、均匀色阶、渐变 CSS、设计 token（CSS 变量 / Tailwind / JSON）。

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct Oklch {
    /// 亮度 0–1
    pub l: f64,
    /// 彩度 0–0.4 左右
    pub c: f64,
    /// 色相 0–360
    pub h: f64,
}

fn to_linear(c: f64) -> f64 {
    if c <= 0.04045 {
        c / 12.92
    } else {
        ((c + 0.055) / 1.055).powf(2.4)
    }
}

fn to_gamma(c: f64) -> f64 {
    if c <= 0.003_130_8 {
        12.92 * c
    } else {
        1.055 * c.powf(1.0 / 2.4) - 0.055
    }
}

/// "#rgb"、"#rrggbb"、"rrggbb" → 0–1 的 sRGB
pub fn parse_hex(s: &str) -> Result<[f64; 3], String> {
    let t = s.trim().trim_start_matches('#');
    let full: String = match t.len() {
        3 => t.chars().flat_map(|c| [c, c]).collect(),
        6 => t.to_string(),
        8 => t[..6].to_string(),
        _ => return Err(format!("\"{s}\" is not a hex color like #3366ff")),
    };
    let v = u32::from_str_radix(&full, 16).map_err(|_| format!("\"{s}\" is not a hex color like #3366ff"))?;
    Ok([((v >> 16) & 0xff) as f64 / 255.0, ((v >> 8) & 0xff) as f64 / 255.0, (v & 0xff) as f64 / 255.0])
}

pub fn to_hex(rgb: [f64; 3]) -> String {
    let b = |x: f64| (x.clamp(0.0, 1.0) * 255.0).round() as u8;
    format!("#{:02x}{:02x}{:02x}", b(rgb[0]), b(rgb[1]), b(rgb[2]))
}

pub fn rgb_to_oklab(rgb: [f64; 3]) -> [f64; 3] {
    let [r, g, b] = rgb.map(to_linear);
    let l = 0.412_221_470_8 * r + 0.536_332_536_3 * g + 0.051_445_992_9 * b;
    let m = 0.211_903_498_2 * r + 0.680_699_545_1 * g + 0.107_396_956_6 * b;
    let s = 0.088_302_461_9 * r + 0.281_718_837_6 * g + 0.629_978_700_5 * b;
    let (l, m, s) = (l.cbrt(), m.cbrt(), s.cbrt());
    [
        0.210_454_255_3 * l + 0.793_617_785_0 * m - 0.004_072_046_8 * s,
        1.977_998_495_1 * l - 2.428_592_205_0 * m + 0.450_593_709_9 * s,
        0.025_904_037_1 * l + 0.782_771_766_2 * m - 0.808_675_766_0 * s,
    ]
}

pub fn oklab_to_rgb(lab: [f64; 3]) -> [f64; 3] {
    let [ll, a, b] = lab;
    let l = ll + 0.396_337_777_4 * a + 0.215_803_757_3 * b;
    let m = ll - 0.105_561_345_8 * a - 0.063_854_172_8 * b;
    let s = ll - 0.089_484_177_5 * a - 1.291_485_548_0 * b;
    let (l, m, s) = (l * l * l, m * m * m, s * s * s);
    [
        4.076_741_662_1 * l - 3.307_711_591_3 * m + 0.230_969_929_2 * s,
        -1.268_438_004_6 * l + 2.609_757_401_1 * m - 0.341_319_396_5 * s,
        -0.004_196_086_3 * l - 0.703_418_614_7 * m + 1.707_614_701_0 * s,
    ]
    .map(to_gamma)
}

pub fn rgb_to_oklch(rgb: [f64; 3]) -> Oklch {
    let [l, a, b] = rgb_to_oklab(rgb);
    let c = (a * a + b * b).sqrt();
    let mut h = b.atan2(a).to_degrees();
    if h < 0.0 {
        h += 360.0;
    }
    Oklch { l, c, h: if c < 1e-4 { 0.0 } else { h } }
}

fn in_gamut(rgb: [f64; 3]) -> bool {
    rgb.iter().all(|&x| (-1e-4..=1.0 + 1e-4).contains(&x))
}

/// OKLCH → sRGB。超出 sRGB 的颜色降彩度（二分），色相、亮度不变
pub fn oklch_to_rgb(c: Oklch) -> [f64; 3] {
    let raw = |chroma: f64| {
        let h = c.h.to_radians();
        oklab_to_rgb([c.l, chroma * h.cos(), chroma * h.sin()])
    };
    let first = raw(c.c);
    if in_gamut(first) {
        return first.map(|x| x.clamp(0.0, 1.0));
    }
    let (mut lo, mut hi) = (0.0, c.c);
    for _ in 0..30 {
        let mid = (lo + hi) / 2.0;
        if in_gamut(raw(mid)) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    raw(lo).map(|x| x.clamp(0.0, 1.0))
}

fn luminance(rgb: [f64; 3]) -> f64 {
    let [r, g, b] = rgb.map(to_linear);
    0.2126 * r + 0.7152 * g + 0.0722 * b
}

/// WCAG 2.x 对比度（1–21）
pub fn wcag_ratio(fg: [f64; 3], bg: [f64; 3]) -> f64 {
    let (a, b) = (luminance(fg), luminance(bg));
    let (hi, lo) = if a > b { (a, b) } else { (b, a) };
    (hi + 0.05) / (lo + 0.05)
}

/// APCA（0.0.98G-4g）Lc：文字在背景上的感知对比度，正数 = 深字浅底
pub fn apca_lc(text: [f64; 3], bg: [f64; 3]) -> f64 {
    let y = |c: [f64; 3]| {
        let [r, g, b] = c.map(|x| x.powf(2.4));
        let y = 0.212_672_9 * r + 0.715_152_2 * g + 0.072_175 * b;
        if y < 0.022 {
            y + (0.022 - y).powf(1.414)
        } else {
            y
        }
    };
    let (yt, yb) = (y(text), y(bg));
    if (yb - yt).abs() < 0.0005 {
        return 0.0;
    }
    let s = if yb > yt { (yb.powf(0.56) - yt.powf(0.57)) * 1.14 } else { (yb.powf(0.65) - yt.powf(0.62)) * 1.14 };
    let out = if s.abs() < 0.1 {
        0.0
    } else if s > 0.0 {
        s - 0.027
    } else {
        s + 0.027
    };
    out * 100.0
}

/// 一个颜色 → 11 档色阶（50…950），按 OKLCH 亮度均匀分布，彩度两头收
pub fn scale(base: [f64; 3]) -> Vec<(u32, String)> {
    let c = rgb_to_oklch(base);
    const STEPS: [(u32, f64); 11] = [(50, 0.97), (100, 0.93), (200, 0.87), (300, 0.79), (400, 0.70), (500, 0.61), (600, 0.53), (700, 0.45), (800, 0.37), (900, 0.29), (950, 0.21)];
    STEPS
        .iter()
        .map(|&(name, l)| {
            let edge = 1.0 - ((l - 0.6).abs() / 0.4).min(1.0).powi(2) * 0.7;
            (name, to_hex(oklch_to_rgb(Oklch { l, c: c.c * edge, h: c.h })))
        })
        .collect()
}

fn grade(ratio: f64) -> &'static str {
    if ratio >= 7.0 {
        "AAA"
    } else if ratio >= 4.5 {
        "AA"
    } else if ratio >= 3.0 {
        "AA large"
    } else {
        "fail"
    }
}

fn hex_arg(a: &Value, name: &str) -> Result<[f64; 3], String> {
    parse_hex(a[name].as_str().ok_or_else(|| format!("missing \"{name}\""))?)
}

pub fn run(op: &str, a: &Value) -> Result<Value, String> {
    match op {
        "inspect" => {
            let rgb = hex_arg(a, "color")?;
            let c = rgb_to_oklch(rgb);
            let white = wcag_ratio(rgb, [1.0; 3]);
            let black = wcag_ratio(rgb, [0.0; 3]);
            Ok(json!({
                "hex": to_hex(rgb),
                "rgb": rgb.map(|x| (x * 255.0).round() as u8),
                "oklch": format!("oklch({:.1}% {:.3} {:.1})", c.l * 100.0, c.c, c.h),
                "l": c.l, "c": c.c, "h": c.h,
                "onWhite": white, "onBlack": black,
                "bestText": if white >= black { "#ffffff" } else { "#000000" },
            }))
        }
        "from_oklch" => {
            let c = Oklch { l: a["l"].as_f64().unwrap_or(0.6), c: a["c"].as_f64().unwrap_or(0.1), h: a["h"].as_f64().unwrap_or(250.0) };
            Ok(json!({ "hex": to_hex(oklch_to_rgb(c)) }))
        }
        "contrast" => {
            let (fg, bg) = (hex_arg(a, "fg")?, hex_arg(a, "bg")?);
            let r = wcag_ratio(fg, bg);
            Ok(json!({ "ratio": (r * 100.0).round() / 100.0, "grade": grade(r), "apca": (apca_lc(fg, bg) * 10.0).round() / 10.0 }))
        }
        "scale" => {
            let rgb = hex_arg(a, "color")?;
            let name = a["name"].as_str().filter(|n| !n.trim().is_empty()).unwrap_or("brand");
            let steps = scale(rgb);
            let css: String = steps.iter().map(|(k, v)| format!("  --{name}-{k}: {v};\n")).collect();
            let tw: serde_json::Map<String, Value> = steps.iter().map(|(k, v)| (k.to_string(), json!(v))).collect();
            Ok(json!({
                "steps": steps.iter().map(|(k, v)| json!({ "step": k, "hex": v, "onWhite": wcag_ratio(parse_hex(v).unwrap_or([0.0; 3]), [1.0; 3]) })).collect::<Vec<_>>(),
                "css": format!(":root {{\n{css}}}\n"),
                "tailwind": json!({ "theme": { "extend": { "colors": { name: tw } } } }),
            }))
        }
        "gradient" => {
            let (from, to) = (hex_arg(a, "from")?, hex_arg(a, "to")?);
            let n = a["stops"].as_u64().unwrap_or(5).clamp(2, 12) as usize;
            let (x, y) = (rgb_to_oklab(from), rgb_to_oklab(to));
            let stops: Vec<String> = (0..n)
                .map(|i| {
                    let t = i as f64 / (n - 1) as f64;
                    to_hex(oklab_to_rgb([0, 1, 2].map(|k| x[k] + (y[k] - x[k]) * t)).map(|v| v.clamp(0.0, 1.0)))
                })
                .collect();
            let angle = a["angle"].as_i64().unwrap_or(90);
            Ok(json!({ "stops": stops, "css": format!("linear-gradient({angle}deg, {})", stops.join(", ")) }))
        }
        other => Err(format!("unknown palette op \"{other}\"")),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hex_roundtrip_through_oklch() {
        for hex in ["#3366ff", "#000000", "#ffffff", "#ff0000", "#0f766e", "#f5a524"] {
            let c = rgb_to_oklch(parse_hex(hex).unwrap());
            assert_eq!(to_hex(oklch_to_rgb(c)), hex, "{c:?}");
        }
        assert_eq!(parse_hex("#abc").unwrap(), parse_hex("aabbcc").unwrap());
        assert!(parse_hex("#12").is_err() && parse_hex("zzzzzz").is_err());
    }

    #[test]
    fn known_oklch_values() {
        let red = rgb_to_oklch([1.0, 0.0, 0.0]);
        assert!((red.l - 0.628).abs() < 0.002 && (red.c - 0.2577).abs() < 0.002 && (red.h - 29.23).abs() < 0.1, "{red:?}");
        let white = rgb_to_oklch([1.0; 3]);
        assert!((white.l - 1.0).abs() < 1e-3 && white.c < 1e-3);
    }

    #[test]
    fn out_of_gamut_keeps_hue_and_stays_valid() {
        let hex = to_hex(oklch_to_rgb(Oklch { l: 0.7, c: 0.4, h: 145.0 }));
        let back = rgb_to_oklch(parse_hex(&hex).unwrap());
        assert!((back.h - 145.0).abs() < 3.0 && (back.l - 0.7).abs() < 0.02, "{hex} {back:?}");
    }

    #[test]
    fn contrast_matches_wcag_reference() {
        assert!((wcag_ratio([0.0; 3], [1.0; 3]) - 21.0).abs() < 1e-9);
        let r = wcag_ratio(parse_hex("#777777").unwrap(), [1.0; 3]);
        assert!((r - 4.48).abs() < 0.01, "{r}");
        assert_eq!(grade(4.48), "AA large");
        let lc = apca_lc([0.0; 3], [1.0; 3]);
        assert!((lc - 106.0).abs() < 1.0, "{lc}");
        assert!(apca_lc([1.0; 3], [0.0; 3]) < -100.0);
    }

    #[test]
    fn scale_is_monotonic_and_exported() {
        let s = scale(parse_hex("#3366ff").unwrap());
        assert_eq!(s.len(), 11);
        let ls: Vec<f64> = s.iter().map(|(_, h)| rgb_to_oklch(parse_hex(h).unwrap()).l).collect();
        assert!(ls.windows(2).all(|w| w[0] > w[1]), "{ls:?}");
        let out = run("scale", &json!({"color": "#3366ff", "name": "blue"})).unwrap();
        assert!(out["css"].as_str().unwrap().contains("--blue-500:"));
        assert_eq!(out["tailwind"]["theme"]["extend"]["colors"]["blue"]["50"], out["steps"][0]["hex"]);
    }

    #[test]
    fn gradient_ends_are_the_inputs() {
        let g = run("gradient", &json!({"from": "#ff0000", "to": "#0000ff", "stops": 3})).unwrap();
        assert_eq!(g["stops"][0], "#ff0000");
        assert_eq!(g["stops"][2], "#0000ff");
        assert!(g["css"].as_str().unwrap().starts_with("linear-gradient(90deg, #ff0000"));
        assert!(run("nope", &json!({})).is_err());
    }
}
