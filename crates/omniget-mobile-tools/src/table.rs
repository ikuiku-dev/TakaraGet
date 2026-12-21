//! 表格分析（新增，给分析/学生用）：读 CSV/TSV，给每列做统计，筛选、排序、分组汇总、直方图，再导出 CSV。
//! 数据都在内存里，最多 MAX_ROWS 行，够手机上看一份导出的报表。

use std::collections::BTreeMap;

use serde::Serialize;
use serde_json::{json, Value};

pub const MAX_ROWS: usize = 200_000;

#[derive(Debug, Clone, PartialEq)]
pub struct Table {
    pub headers: Vec<String>,
    pub rows: Vec<Vec<String>>,
    pub truncated: bool,
}

pub fn sniff_delimiter(text: &str) -> u8 {
    let head: String = text.lines().take(5).collect::<Vec<_>>().join("\n");
    b",;\t|"
        .iter()
        .copied()
        .max_by_key(|d| head.bytes().filter(|b| b == d).count())
        .unwrap_or(b',')
}

pub fn parse(text: &str, has_header: bool) -> Result<Table, String> {
    let text = text.trim_start_matches('\u{feff}');
    let mut reader = csv::ReaderBuilder::new()
        .delimiter(sniff_delimiter(text))
        .has_headers(false)
        .flexible(true)
        .from_reader(text.as_bytes());
    let mut rows: Vec<Vec<String>> = Vec::new();
    let mut truncated = false;
    for rec in reader.records() {
        let rec = rec.map_err(|e| format!("this is not readable CSV: {e}"))?;
        if rows.len() > MAX_ROWS {
            truncated = true;
            break;
        }
        rows.push(rec.iter().map(|c| c.trim().to_string()).collect());
    }
    if rows.is_empty() {
        return Err("the file has no rows".into());
    }
    let width = rows.iter().map(Vec::len).max().unwrap_or(0);
    let headers = if has_header {
        let mut h = rows.remove(0);
        h.resize(width, String::new());
        h.iter().enumerate().map(|(i, x)| if x.is_empty() { format!("column {}", i + 1) } else { x.clone() }).collect()
    } else {
        (1..=width).map(|i| format!("column {i}")).collect()
    };
    for r in &mut rows {
        r.resize(width, String::new());
    }
    Ok(Table { headers, rows, truncated })
}

/// "1.234,5"、"Rp 12.000"、"45%"、"(3)" 这类常见写法都当数字
pub fn number(cell: &str) -> Option<f64> {
    let mut t: String = cell.trim().chars().filter(|c| !matches!(c, ' ' | '\u{a0}' | '$' | '€' | '£' | '%')).collect();
    for p in ["Rp", "IDR", "USD"] {
        t = t.trim_start_matches(p).to_string();
    }
    if t.is_empty() {
        return None;
    }
    let neg = t.starts_with('(') && t.ends_with(')');
    let t = t.trim_matches(|c| c == '(' || c == ')');
    let (dots, commas) = (t.matches('.').count(), t.matches(',').count());
    // 只有一个分隔符、后面正好三位、整数部分不是 0：当千位分隔（"12.500"、"12,500"）
    let grouped = |sep: char| t.split_once(sep).is_some_and(|(i, d)| d.len() == 3 && !matches!(i.trim_start_matches('-'), "" | "0"));
    let norm = match (dots, commas) {
        (0, 0) => t.to_string(),
        (_, 0) if dots > 1 || grouped('.') => t.replace('.', ""),
        (0, 1) if t.split(',').nth(1).is_some_and(|d| d.len() != 3) => t.replace(',', "."),
        (0, _) => t.replace(',', ""),
        _ if t.rfind(',') > t.rfind('.') => t.replace('.', "").replace(',', "."),
        _ => t.replace(',', ""),
    };
    let v: f64 = norm.parse().ok()?;
    v.is_finite().then_some(if neg { -v } else { v })
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ColumnStats {
    pub name: String,
    pub kind: &'static str,
    pub count: usize,
    pub missing: usize,
    pub unique: usize,
    pub min: Option<f64>,
    pub max: Option<f64>,
    pub mean: Option<f64>,
    pub median: Option<f64>,
    pub stdev: Option<f64>,
    pub sum: Option<f64>,
    pub top: Vec<(String, usize)>,
}

fn median(sorted: &[f64]) -> Option<f64> {
    let n = sorted.len();
    (n > 0).then(|| if n % 2 == 1 { sorted[n / 2] } else { (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0 })
}

pub fn describe(t: &Table) -> Vec<ColumnStats> {
    (0..t.headers.len())
        .map(|c| {
            let cells: Vec<&str> = t.rows.iter().map(|r| r[c].as_str()).collect();
            let present: Vec<&str> = cells.iter().copied().filter(|x| !x.is_empty()).collect();
            let mut nums: Vec<f64> = present.iter().filter_map(|x| number(x)).collect();
            let numeric = !present.is_empty() && nums.len() * 10 >= present.len() * 9;
            let mut freq: BTreeMap<&str, usize> = BTreeMap::new();
            for x in &present {
                *freq.entry(x).or_default() += 1;
            }
            let mut top: Vec<(String, usize)> = freq.iter().map(|(k, v)| (k.to_string(), *v)).collect();
            top.sort_by(|a, b| b.1.cmp(&a.1).then(a.0.cmp(&b.0)));
            top.truncate(5);
            let mut s = ColumnStats {
                name: t.headers[c].clone(),
                kind: if numeric { "number" } else { "text" },
                count: present.len(),
                missing: cells.len() - present.len(),
                unique: freq.len(),
                min: None,
                max: None,
                mean: None,
                median: None,
                stdev: None,
                sum: None,
                top,
            };
            if numeric {
                nums.sort_by(f64::total_cmp);
                let n = nums.len() as f64;
                let sum: f64 = nums.iter().sum();
                let mean = sum / n;
                s.min = nums.first().copied();
                s.max = nums.last().copied();
                s.sum = Some(sum);
                s.mean = Some(mean);
                s.median = median(&nums);
                s.stdev = (nums.len() > 1).then(|| (nums.iter().map(|x| (x - mean).powi(2)).sum::<f64>() / (n - 1.0)).sqrt());
            }
            s
        })
        .collect()
}

pub fn column(t: &Table, name: &str) -> Result<usize, String> {
    t.headers
        .iter()
        .position(|h| h.eq_ignore_ascii_case(name))
        .or_else(|| name.parse::<usize>().ok().filter(|i| (1..=t.headers.len()).contains(i)).map(|i| i - 1))
        .ok_or_else(|| format!("no column is named \"{name}\""))
}

/// op：= != > >= < <= contains starts empty notempty
pub fn filter(t: &Table, col: usize, op: &str, value: &str) -> Result<Table, String> {
    let want = number(value);
    let keep = |cell: &str| -> Result<bool, String> {
        let cmp = || match (number(cell), want) {
            (Some(a), Some(b)) => Some(a.total_cmp(&b)),
            _ => None,
        };
        Ok(match op {
            "=" | "==" => cmp().map_or(cell.eq_ignore_ascii_case(value), |o| o.is_eq()),
            "!=" => cmp().map_or(!cell.eq_ignore_ascii_case(value), |o| o.is_ne()),
            ">" => cmp().is_some_and(|o| o.is_gt()),
            ">=" => cmp().is_some_and(|o| o.is_ge()),
            "<" => cmp().is_some_and(|o| o.is_lt()),
            "<=" => cmp().is_some_and(|o| o.is_le()),
            "contains" => cell.to_lowercase().contains(&value.to_lowercase()),
            "starts" => cell.to_lowercase().starts_with(&value.to_lowercase()),
            "empty" => cell.is_empty(),
            "notempty" => !cell.is_empty(),
            other => return Err(format!("unknown filter \"{other}\"")),
        })
    };
    let mut rows = Vec::new();
    for r in &t.rows {
        if keep(&r[col])? {
            rows.push(r.clone());
        }
    }
    Ok(Table { headers: t.headers.clone(), rows, truncated: t.truncated })
}

pub fn sort(t: &mut Table, col: usize, desc: bool) {
    t.rows.sort_by(|a, b| {
        // 空格子不管升降序都排最后
        match (a[col].is_empty(), b[col].is_empty()) {
            (true, false) => return std::cmp::Ordering::Greater,
            (false, true) => return std::cmp::Ordering::Less,
            _ => {}
        }
        let o = match (number(&a[col]), number(&b[col])) {
            (Some(x), Some(y)) => x.total_cmp(&y),
            (Some(_), None) => std::cmp::Ordering::Less,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            _ => a[col].to_lowercase().cmp(&b[col].to_lowercase()),
        };
        if desc {
            o.reverse()
        } else {
            o
        }
    });
}

/// 按 key 列分组，对 value 列做 count/sum/mean/min/max
pub fn group(t: &Table, key: usize, value: Option<usize>) -> Vec<Value> {
    let mut groups: BTreeMap<&str, Vec<f64>> = BTreeMap::new();
    let mut counts: BTreeMap<&str, usize> = BTreeMap::new();
    for r in &t.rows {
        *counts.entry(&r[key]).or_default() += 1;
        if let Some(v) = value.and_then(|v| number(&r[v])) {
            groups.entry(&r[key]).or_default().push(v);
        }
    }
    let mut out: Vec<Value> = counts
        .iter()
        .map(|(k, n)| {
            let v = groups.get(k).cloned().unwrap_or_default();
            let sum: f64 = v.iter().sum();
            json!({
                "key": k, "count": n,
                "sum": value.map(|_| sum),
                "mean": (!v.is_empty()).then(|| sum / v.len() as f64),
                "min": v.iter().copied().reduce(f64::min),
                "max": v.iter().copied().reduce(f64::max),
            })
        })
        .collect();
    out.sort_by(|a, b| {
        let k = |x: &Value| x["sum"].as_f64().unwrap_or(x["count"].as_f64().unwrap_or(0.0));
        k(b).total_cmp(&k(a))
    });
    out
}

pub fn histogram(t: &Table, col: usize, bins: usize) -> Value {
    let nums: Vec<f64> = t.rows.iter().filter_map(|r| number(&r[col])).collect();
    let (Some(lo), Some(hi)) = (nums.iter().copied().reduce(f64::min), nums.iter().copied().reduce(f64::max)) else {
        return json!({ "bins": [] });
    };
    let bins = bins.clamp(1, 50);
    let width = if hi > lo { (hi - lo) / bins as f64 } else { 1.0 };
    let mut counts = vec![0usize; bins];
    for x in &nums {
        counts[(((x - lo) / width) as usize).min(bins - 1)] += 1;
    }
    json!({ "bins": counts.iter().enumerate().map(|(i, c)| json!({ "from": lo + width * i as f64, "to": lo + width * (i + 1) as f64, "count": c })).collect::<Vec<_>>() })
}

pub fn to_csv(t: &Table) -> Result<String, String> {
    let mut w = csv::Writer::from_writer(Vec::new());
    w.write_record(&t.headers).map_err(|e| e.to_string())?;
    for r in &t.rows {
        w.write_record(r).map_err(|e| e.to_string())?;
    }
    String::from_utf8(w.into_inner().map_err(|e| e.to_string())?).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    const SALES: &str = "kota;produk;qty;harga\nSemarang;oli;10;\"Rp 45.000\"\nKendal;oli;4;45000\nSemarang;filter;7;12.500\nSolo;oli;;45000\n";

    #[test]
    fn reads_semicolon_csv_and_describes_columns() {
        let t = parse(SALES, true).unwrap();
        assert_eq!(t.headers, ["kota", "produk", "qty", "harga"]);
        assert_eq!(t.rows.len(), 4);
        let d = describe(&t);
        assert_eq!(d[0].kind, "text");
        assert_eq!(d[0].top[0], ("Semarang".to_string(), 2));
        assert_eq!(d[2].kind, "number");
        assert_eq!((d[2].count, d[2].missing), (3, 1));
        assert_eq!(d[2].sum, Some(21.0));
        assert_eq!(d[2].median, Some(7.0));
        assert_eq!(d[3].max, Some(45000.0));
        assert_eq!(d[3].min, Some(12500.0));
        assert!((d[2].stdev.unwrap() - 3.0).abs() < 1e-9);
    }

    #[test]
    fn numbers_in_local_formats() {
        for (s, v) in [("1.234,5", 1234.5), ("1,234.5", 1234.5), ("12,5", 12.5), ("12,500", 12500.0), ("(3)", -3.0), ("45%", 45.0), ("1.000.000", 1e6), ("-2e3", -2000.0), ("12.500", 12500.0), ("0.125", 0.125), ("2.75", 2.75)] {
            assert_eq!(number(s), Some(v), "{s}");
        }
        assert_eq!(number("abc"), None);
        assert_eq!(number(""), None);
        assert_eq!(number("NaN"), None);
    }

    #[test]
    fn filter_sort_group_histogram_and_export() {
        let t = parse(SALES, true).unwrap();
        let q = column(&t, "QTY").unwrap();
        assert_eq!(column(&t, "4").unwrap(), 3);
        assert!(column(&t, "nope").is_err());
        let big = filter(&t, q, ">=", "7").unwrap();
        assert_eq!(big.rows.len(), 2);
        assert_eq!(filter(&t, 1, "contains", "OL").unwrap().rows.len(), 3);
        assert_eq!(filter(&t, q, "empty", "").unwrap().rows.len(), 1);
        assert!(filter(&t, q, "~", "1").is_err());
        let mut s = t.clone();
        sort(&mut s, q, true);
        assert_eq!(s.rows[0][2], "10");
        assert_eq!(s.rows[3][2], "");
        let g = group(&t, 0, Some(q));
        assert_eq!(g[0]["key"], "Semarang");
        assert_eq!(g[0]["sum"], 17.0);
        assert_eq!(g[0]["count"], 2);
        let h = histogram(&t, q, 3);
        assert_eq!(h["bins"].as_array().unwrap().iter().map(|b| b["count"].as_u64().unwrap()).sum::<u64>(), 3);
        let csv = to_csv(&big).unwrap();
        assert!(csv.starts_with("kota,produk,qty,harga\n") && csv.contains("Rp 45.000"));
        assert!(parse("", true).is_err());
        let ragged = parse("a,b\n1\n2,3,4", true).unwrap();
        assert_eq!(ragged.headers, ["a", "b", "column 3"]);
    }
}
