//! UI 组件库浏览（桌面端「components」的手机版）：读 shadcn/ui 公开的 registry，列出组件、看源码和要装的依赖。

use serde_json::{json, Value};

pub const BASE: &str = "https://ui.shadcn.com/r";

pub fn index_url() -> String {
    format!("{BASE}/index.json")
}

pub fn valid_name(name: &str) -> bool {
    !name.is_empty() && name.len() < 64 && name.chars().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-')
}

pub fn item_url(style: &str, name: &str) -> Result<String, String> {
    if !valid_name(name) || !valid_name(style) {
        return Err(format!("\"{name}\" is not a component name"));
    }
    Ok(format!("{BASE}/styles/{style}/{name}.json"))
}

/// index.json 是数组，旧版是 { items: [...] }
pub fn list(body: &Value, kind: Option<&str>) -> Vec<Value> {
    let items = body.as_array().or_else(|| body["items"].as_array()).cloned().unwrap_or_default();
    let mut out: Vec<Value> = items
        .into_iter()
        .filter(|i| kind.is_none_or(|k| i["type"].as_str().is_some_and(|t| t.ends_with(k))))
        .map(|i| json!({ "name": i["name"], "type": i["type"], "description": i["description"], "dependencies": i["dependencies"], "uses": i["registryDependencies"] }))
        .collect();
    out.sort_by(|a, b| a["name"].as_str().cmp(&b["name"].as_str()));
    out
}

pub fn item(body: &Value) -> Result<Value, String> {
    let files: Vec<Value> = body["files"]
        .as_array()
        .map(|f| f.iter().map(|x| json!({ "path": x["path"].as_str().or(x["target"].as_str()), "content": x["content"] })).collect())
        .unwrap_or_default();
    if body["name"].is_null() {
        return Err("the registry sent no component".into());
    }
    let deps: Vec<String> = body["dependencies"].as_array().map(|d| d.iter().filter_map(Value::as_str).map(str::to_string).collect()).unwrap_or_default();
    let name = body["name"].as_str().unwrap_or("");
    Ok(json!({
        "name": name, "type": body["type"], "files": files,
        "dependencies": deps, "uses": body["registryDependencies"],
        "install": format!("npx shadcn@latest add {name}"),
        "npm": (!deps.is_empty()).then(|| format!("npm i {}", deps.join(" "))),
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lists_and_reads_components() {
        let idx = json!([{"name": "card", "type": "registry:ui"}, {"name": "button", "type": "registry:ui", "dependencies": ["@radix-ui/react-slot"]}, {"name": "login-01", "type": "registry:block"}]);
        let l = list(&idx, Some("ui"));
        assert_eq!(l.len(), 2);
        assert_eq!(l[0]["name"], "button");
        assert_eq!(list(&json!({"items": idx}), None).len(), 3);
        let it = item(&json!({"name": "button", "type": "registry:ui", "dependencies": ["@radix-ui/react-slot"], "files": [{"path": "ui/button.tsx", "content": "export"}]})).unwrap();
        assert_eq!(it["install"], "npx shadcn@latest add button");
        assert_eq!(it["npm"], "npm i @radix-ui/react-slot");
        assert_eq!(it["files"][0]["path"], "ui/button.tsx");
        assert!(item(&json!({})).is_err());
        assert_eq!(item_url("new-york-v4", "button").unwrap(), "https://ui.shadcn.com/r/styles/new-york-v4/button.json");
        assert!(item_url("new-york-v4", "../x").is_err());
    }
}
