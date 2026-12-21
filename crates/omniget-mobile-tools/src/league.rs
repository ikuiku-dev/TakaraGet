//! League（桌面端读游戏客户端的实时数据，手机上连不到，所以换成 Riot 公开的 Data Dragon）：
//! 英雄列表、技能冷却（按等级）、被动，可选「技能急速」换算实际冷却。

use serde_json::{json, Value};

pub const CDN: &str = "https://ddragon.leagueoflegends.com";

pub fn versions_url() -> String {
    format!("{CDN}/api/versions.json")
}

pub fn champions_url(version: &str, locale: &str) -> String {
    format!("{CDN}/cdn/{version}/data/{locale}/champion.json")
}

pub fn champion_url(version: &str, locale: &str, id: &str) -> String {
    format!("{CDN}/cdn/{version}/data/{locale}/champion/{id}.json")
}

pub fn valid_id(id: &str) -> bool {
    !id.is_empty() && id.len() < 40 && id.chars().all(|c| c.is_ascii_alphanumeric())
}

pub fn valid_locale(l: &str) -> bool {
    l.len() == 5 && l.as_bytes()[2] == b'_' && l.chars().filter(|c| *c != '_').all(|c| c.is_ascii_alphabetic())
}

pub fn latest(versions: &Value) -> Result<String, String> {
    versions
        .as_array()
        .and_then(|a| a.iter().filter_map(Value::as_str).find(|v| !v.starts_with("lolpatch")))
        .map(str::to_string)
        .ok_or_else(|| "Data Dragon sent no version list".into())
}

pub fn champions(body: &Value, version: &str) -> Vec<Value> {
    let mut list: Vec<Value> = body["data"]
        .as_object()
        .map(|m| {
            m.values()
                .map(|c| {
                    json!({
                        "id": c["id"], "name": c["name"], "title": c["title"], "tags": c["tags"],
                        "icon": format!("{CDN}/cdn/{version}/img/champion/{}", c["image"]["full"].as_str().unwrap_or("")),
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    list.sort_by(|a, b| a["name"].as_str().cmp(&b["name"].as_str()));
    list
}

/// 技能急速 h：实际冷却 = 基础 × 100 / (100 + h)
pub fn haste(cd: f64, ability_haste: f64) -> f64 {
    (cd * 100.0 / (100.0 + ability_haste.max(0.0)) * 100.0).round() / 100.0
}

pub fn champion(body: &Value, id: &str, ability_haste: f64) -> Result<Value, String> {
    let c = &body["data"][id];
    if c.is_null() {
        return Err(format!("no champion \"{id}\" in this patch"));
    }
    let keys = ["Q", "W", "E", "R"];
    let spells: Vec<Value> = c["spells"]
        .as_array()
        .map(|s| {
            s.iter()
                .enumerate()
                .map(|(i, sp)| {
                    let base: Vec<f64> = sp["cooldown"].as_array().map(|a| a.iter().filter_map(Value::as_f64).collect()).unwrap_or_default();
                    json!({
                        "key": keys.get(i).copied().unwrap_or("?"),
                        "name": sp["name"], "cooldown": base,
                        "withHaste": base.iter().map(|x| haste(*x, ability_haste)).collect::<Vec<_>>(),
                        "cost": sp["costBurn"], "range": sp["rangeBurn"],
                        "description": strip_tags(sp["description"].as_str().unwrap_or("")),
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    Ok(json!({
        "id": c["id"], "name": c["name"], "title": c["title"],
        "passive": { "name": c["passive"]["name"], "description": strip_tags(c["passive"]["description"].as_str().unwrap_or("")) },
        "spells": spells, "abilityHaste": ability_haste,
    }))
}

fn strip_tags(s: &str) -> String {
    let mut out = String::new();
    let mut inside = false;
    for ch in s.chars() {
        match ch {
            '<' => inside = true,
            '>' => inside = false,
            _ if !inside => out.push(ch),
            _ => {}
        }
    }
    out.split_whitespace().collect::<Vec<_>>().join(" ")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_versions_list_and_champion() {
        assert_eq!(latest(&json!(["lolpatch_7.20", "15.1.1", "14.24.1"])).unwrap(), "15.1.1");
        assert!(latest(&json!({})).is_err());
        let list = champions(&json!({"data": {"Zed": {"id": "Zed", "name": "Zed", "title": "t", "tags": ["Assassin"], "image": {"full": "Zed.png"}}, "Ahri": {"id": "Ahri", "name": "Ahri", "image": {"full": "Ahri.png"}}}}), "15.1.1");
        assert_eq!(list[0]["id"], "Ahri");
        assert_eq!(list[1]["icon"], "https://ddragon.leagueoflegends.com/cdn/15.1.1/img/champion/Zed.png");
        let body = json!({"data": {"Ahri": {"id": "Ahri", "name": "Ahri", "title": "the Nine-Tailed Fox",
            "passive": {"name": "Essence Theft", "description": "<b>Heals</b>  on kill"},
            "spells": [{"name": "Orb", "cooldown": [7, 7, 7, 7, 7], "costBurn": "55", "rangeBurn": "970", "description": "x"},
                       {"name": "Spirit Rush", "cooldown": [130, 105, 80]}]}}});
        let c = champion(&body, "Ahri", 20.0).unwrap();
        assert_eq!(c["passive"]["description"], "Heals on kill");
        assert_eq!(c["spells"][1]["key"], "W");
        assert_eq!(c["spells"][1]["withHaste"][0], 108.33);
        assert!(champion(&body, "Zed", 0.0).is_err());
        assert!(valid_id("MonkeyKing") && !valid_id("../x") && valid_locale("id_ID") && !valid_locale("id-ID"));
        assert_eq!(champion_url("15.1.1", "id_ID", "Ahri"), "https://ddragon.leagueoflegends.com/cdn/15.1.1/data/id_ID/champion/Ahri.json");
    }
}
