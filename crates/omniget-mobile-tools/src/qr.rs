//! 二维码（新增）：文字、链接、Wi-Fi、联系人 → SVG 和点阵，给海报、名片、课堂签到用。

use qrcode::{render::svg, EcLevel, QrCode};
use serde_json::{json, Value};

fn escape_wifi(s: &str) -> String {
    s.chars().flat_map(|c| if matches!(c, '\\' | ';' | ',' | ':' | '"') { vec!['\\', c] } else { vec![c] }).collect()
}

pub fn wifi(ssid: &str, password: &str, security: &str, hidden: bool) -> String {
    let t = match security.to_ascii_uppercase().as_str() {
        "" if !password.is_empty() => "WPA".to_string(),
        "" | "NONE" | "NOPASS" => "nopass".to_string(),
        "WEP" => "WEP".into(),
        _ => "WPA".into(),
    };
    let pass = if t == "nopass" { String::new() } else { format!("P:{};", escape_wifi(password)) };
    format!("WIFI:T:{t};S:{};{pass}{}", escape_wifi(ssid), if hidden { "H:true;;" } else { ";" })
}

pub fn vcard(name: &str, phone: &str, email: &str, org: &str) -> String {
    let mut v = format!("BEGIN:VCARD\nVERSION:3.0\nFN:{name}\n");
    for (k, x) in [("TEL", phone), ("EMAIL", email), ("ORG", org)] {
        if !x.is_empty() {
            v.push_str(&format!("{k}:{x}\n"));
        }
    }
    v + "END:VCARD"
}

pub fn make(data: &str, level: &str) -> Result<Value, String> {
    if data.is_empty() {
        return Err("nothing to encode".into());
    }
    let ec = match level {
        "L" | "l" => EcLevel::L,
        "Q" | "q" => EcLevel::Q,
        "H" | "h" => EcLevel::H,
        _ => EcLevel::M,
    };
    let code = QrCode::with_error_correction_level(data.as_bytes(), ec).map_err(|e| format!("too much text for one QR code: {e}"))?;
    let width = code.width();
    let rows: Vec<String> = code
        .to_colors()
        .chunks(width)
        .map(|r| r.iter().map(|c| if *c == qrcode::Color::Dark { '1' } else { '0' }).collect())
        .collect();
    let image = code.render::<svg::Color<'_>>().min_dimensions(256, 256).quiet_zone(true).build();
    Ok(json!({ "size": width, "rows": rows, "svg": image, "chars": data.chars().count() }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_codes_and_payloads() {
        let q = make("https://omniget.app", "M").unwrap();
        let n = q["size"].as_u64().unwrap() as usize;
        assert!(n >= 21 && (n - 21).is_multiple_of(4));
        let rows = q["rows"].as_array().unwrap();
        assert_eq!(rows.len(), n);
        assert!(rows[0].as_str().unwrap().starts_with("1111111"));
        assert!(q["svg"].as_str().unwrap().contains("<svg"));
        assert!(make("", "M").is_err());
        assert!(make(&"x".repeat(5000), "H").is_err());
        assert_eq!(wifi("Kos; Lt 2", "p@ss:1", "wpa2", false), "WIFI:T:WPA;S:Kos\\; Lt 2;P:p@ss\\:1;;");
        assert_eq!(wifi("Cafe", "", "none", true), "WIFI:T:nopass;S:Cafe;H:true;;");
        assert_eq!(vcard("Zen", "0812", "", "TOP 1"), "BEGIN:VCARD\nVERSION:3.0\nFN:Zen\nTEL:0812\nORG:TOP 1\nEND:VCARD");
    }
}
