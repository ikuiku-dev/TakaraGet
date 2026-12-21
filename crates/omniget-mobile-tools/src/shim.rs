//! 桌面端 omniget-core 里几个小功能的手机端实现。搬过来的模块原来调 `crate::shim::…`，
//! 这里给出同名、同签名的版本：数据目录和代理由手机端初始化时设置（[`configure`]），
//! 密钥存在数据目录里（Android 的应用私有目录，别的 App 读不到）。

use std::path::PathBuf;
use std::sync::RwLock;

#[derive(Debug, Clone, Default)]
struct Config {
    data_dir: Option<PathBuf>,
    proxy: Option<String>,
}

static CONFIG: RwLock<Config> = RwLock::new(Config { data_dir: None, proxy: None });

/// 手机端初始化时调：工具箱的数据目录（画板、选择器、密钥）和要走的代理（None = 直连）
pub fn configure(data_dir: Option<PathBuf>, proxy: Option<String>) {
    let mut c = CONFIG.write().unwrap_or_else(|e| e.into_inner());
    c.data_dir = data_dir;
    c.proxy = proxy.filter(|p| !p.trim().is_empty());
}

fn config() -> Config {
    CONFIG.read().unwrap_or_else(|e| e.into_inner()).clone()
}

/// 测试用：改全局设置的测试拿住这把锁，免得并行的测试互相看见对方的目录
/// 用异步锁：拿着它的测试中间要 await
#[cfg(test)]
pub(crate) async fn test_lock() -> tokio::sync::MutexGuard<'static, ()> {
    static LOCK: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());
    LOCK.lock().await
}

pub mod paths {
    use std::path::PathBuf;
    pub fn app_data_dir() -> Option<PathBuf> {
        super::config().data_dir
    }
}

pub mod blocking {
    use std::future::Future;
    use std::pin::Pin;
    use std::task::{Context, Poll};

    #[derive(Debug, Clone, Copy)]
    pub struct BlockingError;

    impl std::fmt::Display for BlockingError {
        fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
            f.write_str("the background work stopped before it finished")
        }
    }

    impl std::error::Error for BlockingError {}

    pub struct BlockingHandle<R>(tokio::task::JoinHandle<R>);

    impl<R> Future for BlockingHandle<R> {
        type Output = Result<R, BlockingError>;
        fn poll(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<Self::Output> {
            Pin::new(&mut self.0).poll(cx).map(|r| r.map_err(|_| BlockingError))
        }
    }

    pub fn spawn_blocking<F, R>(f: F) -> BlockingHandle<R>
    where
        F: FnOnce() -> R + Send + 'static,
        R: Send + 'static,
    {
        BlockingHandle(tokio::task::spawn_blocking(f))
    }
}

pub mod egress {
    use std::net::IpAddr;

    /// 公网地址（不是本机、局域网、保留网段）。和桌面端 egress::is_public 一样
    pub fn is_public(ip: IpAddr) -> bool {
        match ip {
            IpAddr::V4(a) => {
                let [x, y, z, _] = a.octets();
                !(x == 0
                    || x == 10
                    || x == 127
                    || x >= 224
                    || (x == 100 && (64..=127).contains(&y))
                    || (x == 169 && y == 254)
                    || (x == 172 && (16..=31).contains(&y))
                    || (x == 192 && (y == 0 || y == 168 || (y == 88 && z == 99)))
                    || (x == 198 && (y == 18 || y == 19 || (y == 51 && z == 100)))
                    || (x == 203 && y == 0 && z == 113))
            }
            IpAddr::V6(a) => {
                let s = a.segments();
                (s[0] & 0xe000) == 0x2000
                    && s[0] != 0x2002
                    && !(s[0] == 0x2001 && (s[1] < 0x0200 || s[1] == 0x0db8))
                    && !(s[0] == 0x3fff && s[1] <= 0x0fff)
            }
        }
    }
}

pub mod http_client {
    pub fn is_local_target(url: &reqwest::Url) -> bool {
        match url.host() {
            Some(url::Host::Domain(name)) => name == "localhost" || name.ends_with(".localhost"),
            Some(url::Host::Ipv4(ip)) => ip.is_loopback() || ip.is_unspecified(),
            Some(url::Host::Ipv6(ip)) => ip.is_loopback() || ip.is_unspecified(),
            None => false,
        }
    }

    /// 手机上没有代理池
    pub fn pool_in_use() -> bool {
        false
    }

    pub fn proxy_url() -> Option<String> {
        super::config().proxy
    }

    pub fn apply_global_proxy(builder: reqwest::ClientBuilder) -> reqwest::ClientBuilder {
        let builder = builder.use_rustls_tls().tcp_nodelay(true);
        match proxy_url().and_then(|p| reqwest::Proxy::all(p).ok()) {
            Some(p) => builder.proxy(p),
            None => builder,
        }
    }
}

pub mod proxy_pool {
    pub fn id_of(_proxy: &str) -> String {
        "settings".to_string()
    }
    pub fn pick_id(_id: &str) -> Option<String> {
        None
    }
    pub fn report(_proxy: &str, _ok: bool) {}
}

pub mod recycle_bin {
    /// 手机上没有系统回收站：调用方会退回到直接删除
    pub fn move_to_trash(_path: &std::path::Path) -> Result<(), String> {
        Err("no recycle bin on this device".into())
    }
}

/// 密钥（比如 ScrapeCreators 的 API key）：每个一个文件，权限只给自己。手机上数据目录本来就是应用私有的
pub mod secrets {
    use std::path::PathBuf;

    fn file(namespace: &str, account: &str) -> Result<PathBuf, String> {
        let ok = |s: &str| !s.is_empty() && s.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_');
        if !ok(namespace) || !ok(account) {
            return Err("invalid secret name".into());
        }
        let dir = super::paths::app_data_dir().ok_or("the app data folder is not set")?.join("secrets");
        Ok(dir.join(format!("{namespace}.{account}")))
    }

    pub fn get(namespace: &str, account: &str) -> Result<Option<String>, String> {
        match std::fs::read_to_string(file(namespace, account)?) {
            Ok(s) => Ok(Some(s)),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(None),
            Err(e) => Err(e.to_string()),
        }
    }

    pub fn set(namespace: &str, account: &str, value: &str) -> Result<(), String> {
        let path = file(namespace, account)?;
        let dir = path.parent().ok_or("invalid secret path")?;
        std::fs::create_dir_all(dir).map_err(|e| e.to_string())?;
        let tmp = path.with_extension("tmp");
        {
            use std::io::Write;
            let mut o = std::fs::OpenOptions::new();
            o.write(true).create(true).truncate(true);
            #[cfg(unix)]
            {
                use std::os::unix::fs::OpenOptionsExt;
                o.mode(0o600);
            }
            let mut f = o.open(&tmp).map_err(|e| e.to_string())?;
            f.write_all(value.as_bytes()).map_err(|e| e.to_string())?;
            f.sync_all().map_err(|e| e.to_string())?;
        }
        std::fs::rename(&tmp, &path).map_err(|e| e.to_string())
    }

    pub fn delete(namespace: &str, account: &str) -> Result<(), String> {
        match std::fs::remove_file(file(namespace, account)?) {
            Ok(()) => Ok(()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
            Err(e) => Err(e.to_string()),
        }
    }
}

pub fn now_ms() -> i64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}
