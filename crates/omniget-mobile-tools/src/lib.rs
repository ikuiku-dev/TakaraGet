//! OmniGet 手机端的工具箱（桌面端「超能力」里能在手机上跑的部分）。
//!
//! 逻辑从桌面端的 omniget-devtools、omniget-convert、omniget-research 搬过来（尽量原样，测试一起搬），
//! 只把依赖桌面端 omniget-core 的几处换成本 crate 的小实现（`shim`）。
//! 对外只有一个入口：[`run`]，参数和结果都是 JSON，手机端（omniget-mobile 的 UniFFI 层）原样转给 Kotlin / Swift。

pub mod board;
pub mod branding;
pub mod books;
pub mod cite;
pub mod components;
pub mod convert;
pub mod cutout;
pub mod devtools;
pub mod fonts;
pub mod icons;
pub mod league;
pub mod lrc;
pub mod motion;
pub mod palette;
pub mod palette_extract;
pub mod read;
pub mod pdf;
pub mod qr;
pub mod research;
mod run;
pub mod shim;
pub mod similar;
pub mod storage;
pub mod study;
pub mod table;
pub mod text;
pub mod transfer;
pub mod video;

pub use run::{run, TOOLS};
