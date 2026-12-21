//! Brand kit: one main colour, two fonts and a few words of voice become a colour scale, a neutral scale, contrast
//! checks, CSS variables, design tokens (W3C draft format) and a one-page brand sheet in Markdown.

use serde_json::{json, Value};

use crate::palette::{oklch_to_rgb, parse_hex, rgb_to_oklch, scale, to_hex, wcag_ratio, Oklch};

fn slug(s: &str) -> String {
    let mut out = String::new();
    for c in s.trim().to_lowercase().chars() {
        if c.is_ascii_alphanumeric() {
            out.push(c);
        } else if !out.ends_with('-') && !out.is_empty() {
            out.push('-');
        }
    }
    let out = out.trim_end_matches('-').to_string();
    if out.is_empty() {
        "brand".into()
    } else {
        out
    }
}

/// grey with a hint of the brand hue, same 11 steps as the colour scale
fn neutral(base: [f64; 3]) -> Vec<(u32, String)> {
    let h = rgb_to_oklch(base).h;
    const STEPS: [(u32, f64); 11] =
        [(50, 0.985), (100, 0.967), (200, 0.928), (300, 0.872), (400, 0.707), (500, 0.551), (600, 0.446), (700, 0.373), (800, 0.278), (900, 0.21), (950, 0.13)];
    STEPS.iter().map(|&(k, l)| (k, to_hex(oklch_to_rgb(Oklch { l, c: 0.012, h })))).collect()
}

fn words(v: &Value) -> Vec<String> {
    match v {
        Value::Array(a) => a.iter().filter_map(|x| x.as_str()).map(str::trim).filter(|s| !s.is_empty()).map(str::to_string).collect(),
        Value::String(s) => s.split([',', '\n']).map(str::trim).filter(|s| !s.is_empty()).map(str::to_string).collect(),
        _ => Vec::new(),
    }
}

pub fn kit(a: &Value) -> Result<Value, String> {
    let name = a["name"].as_str().map(str::trim).filter(|s| !s.is_empty()).unwrap_or("Brand").to_string();
    let id = slug(&name);
    let primary = parse_hex(a["color"].as_str().unwrap_or("#3366ff"))?;
    let accent = match a["accent"].as_str() {
        Some(h) if !h.trim().is_empty() => parse_hex(h)?,
        _ => {
            // the opposite hue at the same lightness and chroma
            let c = rgb_to_oklch(primary);
            oklch_to_rgb(Oklch { h: (c.h + 180.0) % 360.0, ..c })
        }
    };
    let heading = a["heading"].as_str().map(str::trim).filter(|s| !s.is_empty()).unwrap_or("Geist").to_string();
    let body = a["body"].as_str().map(str::trim).filter(|s| !s.is_empty()).unwrap_or("Inter").to_string();
    let voice = words(&a["voice"]);
    let tagline = a["tagline"].as_str().map(str::trim).unwrap_or("").to_string();
    let (p, acc, n) = (scale(primary), scale(accent), neutral(primary));
    let main = to_hex(primary);
    let on_white = (wcag_ratio(primary, [1.0; 3]) * 100.0).round() / 100.0;
    let on_black = (wcag_ratio(primary, [0.0; 3]) * 100.0).round() / 100.0;
    let text_on_main = if on_white >= on_black { "#ffffff" } else { "#000000" };

    let mut css = String::from(":root {\n");
    for (group, steps) in [("primary", &p), ("accent", &acc), ("neutral", &n)] {
        for (k, v) in steps.iter() {
            css.push_str(&format!("  --{id}-{group}-{k}: {v};\n"));
        }
    }
    css.push_str(&format!("  --{id}-font-heading: \"{heading}\", system-ui, sans-serif;\n  --{id}-font-body: \"{body}\", system-ui, sans-serif;\n}}\n"));

    let group = |steps: &Vec<(u32, String)>| -> Value {
        Value::Object(steps.iter().map(|(k, v)| (k.to_string(), json!({ "$type": "color", "$value": v }))).collect())
    };
    let tokens = json!({
        id.clone(): {
            "color": { "primary": group(&p), "accent": group(&acc), "neutral": group(&n) },
            "font": {
                "heading": { "$type": "fontFamily", "$value": [heading, "system-ui", "sans-serif"] },
                "body": { "$type": "fontFamily", "$value": [body, "system-ui", "sans-serif"] },
            },
        }
    });

    let mut sheet = format!("# {name}\n\n");
    if !tagline.is_empty() {
        sheet.push_str(&format!("> {tagline}\n\n"));
    }
    sheet.push_str(&format!(
        "## Colour\n\n- Main: {main} (text on it: {text_on_main}; contrast {on_white}:1 on white, {on_black}:1 on black)\n- Accent: {}\n- Neutral: {} to {}\n\n## Type\n\n- Headings: {heading}\n- Body: {body}\n",
        to_hex(accent),
        n[0].1,
        n[n.len() - 1].1
    ));
    if !voice.is_empty() {
        sheet.push_str(&format!("\n## Voice\n\n{}\n", voice.iter().map(|w| format!("- {w}")).collect::<Vec<_>>().join("\n")));
    }

    Ok(json!({
        "name": name,
        "id": id,
        "main": main,
        "textOnMain": text_on_main,
        "contrast": { "onWhite": on_white, "onBlack": on_black },
        "primary": p.iter().map(|(k, v)| json!({ "step": k, "hex": v })).collect::<Vec<_>>(),
        "accent": acc.iter().map(|(k, v)| json!({ "step": k, "hex": v })).collect::<Vec<_>>(),
        "neutral": n.iter().map(|(k, v)| json!({ "step": k, "hex": v })).collect::<Vec<_>>(),
        "fonts": { "heading": heading, "body": body },
        "voice": voice,
        "css": css,
        "tokens": tokens,
        "sheet": sheet,
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn slug_is_safe_for_css() {
        assert_eq!(slug("Kopi Senja & Co."), "kopi-senja-co");
        assert_eq!(slug("  "), "brand");
        assert_eq!(slug("ÁÉ"), "brand");
    }

    #[test]
    fn a_kit_has_scales_tokens_and_a_sheet() {
        let k = kit(&json!({"name": "Kopi Senja", "color": "#7a3e1d", "heading": "Fraunces", "voice": "warm, local, honest", "tagline": "Kopi sore"})).unwrap();
        assert_eq!(k["id"], "kopi-senja");
        assert_eq!(k["main"], "#7a3e1d");
        assert_eq!(k["textOnMain"], "#ffffff");
        assert_eq!(k["primary"].as_array().unwrap().len(), 11);
        assert_eq!(k["neutral"].as_array().unwrap().len(), 11);
        assert_eq!(k["voice"], json!(["warm", "local", "honest"]));
        assert_eq!(k["fonts"]["body"], "Inter");
        let css = k["css"].as_str().unwrap();
        assert!(css.contains("--kopi-senja-primary-500:"));
        assert!(css.contains("--kopi-senja-font-heading: \"Fraunces\""));
        assert_eq!(k["tokens"]["kopi-senja"]["color"]["accent"]["500"]["$type"], "color");
        let sheet = k["sheet"].as_str().unwrap();
        assert!(sheet.starts_with("# Kopi Senja\n\n> Kopi sore"));
        assert!(sheet.contains("- honest"));
        assert!(k["contrast"]["onWhite"].as_f64().unwrap() > 4.5);
    }

    #[test]
    fn a_light_colour_gets_dark_text_and_bad_input_fails() {
        let k = kit(&json!({"color": "#ffe14d", "accent": "#123456"})).unwrap();
        assert_eq!(k["textOnMain"], "#000000");
        assert_eq!(k["accent"].as_array().unwrap().len(), 11);
        assert!(k["sheet"].as_str().unwrap().contains("- Accent: #123456"));
        assert!(kit(&json!({"color": "blue"})).is_err());
    }
}
