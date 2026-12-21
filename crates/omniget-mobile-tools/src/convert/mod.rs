pub mod data;

use serde::Deserialize;

/// 转换选项（和桌面端 convert::ConvertOptions 一样；数据转换只用 pretty、sort_keys）
#[derive(Deserialize, Default, Clone, Debug)]
#[serde(default, rename_all = "camelCase")]
pub struct ConvertOptions {
    pub pretty: Option<bool>,
    pub sort_keys: Option<bool>,
    pub quality: Option<u8>,
    pub max_width: Option<u32>,
    pub max_height: Option<u32>,
    pub overwrite: Option<bool>,
    pub vector_preset: Option<String>,
}
