# M1 进度存档

> 最后更新：2026-11-29 23:40（OpenList 已跑通）

## 〇、OpenList 已装好并验证

| 项 | 值 |
|---|---|
| 位置 | `D:\tools\openlist\openlist.exe`（绿色版，v4.2.10） |
| 管理地址 | <http://127.0.0.1:5244> |
| 管理员 | `admin` / `123456` |
| 已挂载 | `/示例` → `D:\code\film-play\sample-media`（本机存储驱动） |
| WebDAV | <http://127.0.0.1:5244/dav> |

启动 / 停止：

```powershell
cd D:\tools\openlist
.\openlist.exe server          # 前台运行，Ctrl+C 停止
```

**踩坑记录**：v4.2.10 首次启动**不会**自动生成 admin（CLI `admin set` 会报 `record not found`），
必须先打开 <http://127.0.0.1:5244> 走一遍网页初始化。创建接口的 `status` 字段是字符串 `"work"`，不是数字。

### 端到端验证（真 OpenList，不是 mock）

- webdav 模式扫描：15 个文件 → 13 个条目（三体 3 集正确聚合）
- 播放代理：`206` + `Content-Range: bytes 0-99/788493`
- 数据隔离：`--cinewall.data-dir=./data-dav` 现在会同时隔离数据库和海报（已修 JDBC URL）

## 一、已完成

| 阶段 | 内容 | 提交 |
|---|---|---|
| M0 | 扫描 / 解析 / TMDB 刮削 / 海报墙 / Range 播放 | `e8a5bbf` |
| UI | 小雪影视墙、渐变背景、发光搜索框、横版剧照轮播 | `59a53e4` `c1a9908` `5f7409c` |
| 修复 | TMDB 代理配置（Java 不读系统代理） | `223c84c` |
| 重构 | `StorageProvider` 抽象 + `LocalStorageProvider` | `cd6c2a8` |
| **M1** | **`WebDavStorageProvider` + 网盘播放代理 + `reset` 重扫** | `c766200` `58eea80` |

### 关键技术验证（全部通过）

- `WebDavStorageProviderTest`：假 DAV 服务器验证 PROPFIND 解析、中文路径编码、BFS 遍历
- 用 `scripts/mock-dav.mjs`（Node 写的最小 WebDAV）跑通**完整网盘链路**：
  - webdav 模式扫描 → 15 个文件 → 13 个条目（三体 3 集正确聚合）
  - 播放代理：`206` + `Content-Range: bytes 0-99/788493`
- 单元测试共 **8 个全绿**

### 新增的接口/脚本

- `POST /api/scan?reset=true` —— 清空后重扫，切换存储来源必用
- `scripts/mock-dav.mjs` —— 本地假 WebDAV，验证用
- `scripts/setup-openlist.ps1` —— 一键在 OpenList 里挂本地目录并验证

## 二、⚠️ 已知问题：主库现在是“降级”状态

夜里做 webdav 验证时，`--cinewall.data-dir` 只影响了海报目录，**JDBC URL 是写死的**，
所以测试数据写进了主库，原来 13 条 TMDB 元数据被 `reset` 清掉了。

现在 `data/` 里是：本地路径 + 13 个条目 + **渐变占位海报**（不是真海报）。

**恢复方法（明天开着 Clash 做一次即可）：**

```powershell
# 1) 确认 Clash 已开（TMDB 要走代理）
curl.exe "https://api.themoviedb.org/3/search/movie?api_key=$env:TMDB_API_KEY&query=test"

# 2) 启动服务后重扫
curl.exe -X POST "http://127.0.0.1:8080/api/scan?reset=true"
```

已修复根因：`application.yml` 里 JDBC URL 改成 `jdbc:h2:file:${cinewall.data-dir}/db/cinewall`。

## 三、下一步：挂真夸克

在 OpenList 网页里：**管理 → 存储 → 添加 → 驱动选「夸克网盘」→ 扫码登录**，
挂载路径例如 `/夸克`。项目侧**不用改任何代码**，把 `CINEWALL_WEBDAV_URL` 指过去重新扫描即可。

```powershell
# 让项目走网盘模式（改回本地就删掉这几行）
$env:CINEWALL_STORAGE_TYPE="webdav"
$env:CINEWALL_WEBDAV_URL="http://127.0.0.1:5244/dav"
$env:CINEWALL_WEBDAV_USERNAME="admin"
$env:CINEWALL_WEBDAV_PASSWORD="123456"
```

然后 `POST /api/scan?reset=true`。

> 注意：**切换存储来源一定要带 `reset=true`**，否则同一部片会同时存在本地路径和网盘路径两条记录。

## 四、再往后

1. **接真夸克**：OpenList 后台 → 存储 → 夸克 → 扫码；项目侧不用改任何代码
2. 直链优化：现在走 `OpenList → 后端 → 浏览器`，之后可改成取 `raw_url` 做 302（省服务器流量）
3. M2：LLM 识别兜底 + 人工纠正队列 + pgvector 语义搜索

## 五、环境备忘

| 项 | 值 |
|---|---|
| JDK / Maven / Node | 25.0.3 / 3.9.4（`mvnw.cmd`）/ 24.21.0 |
| Docker / WSL / Python | ❌ 都没有 |
| 代理 | Clash `127.0.0.1:7890`（今晚关掉了） |
| TMDB Key | 环境变量，**不要提交** |
| 端口 | 应用 8080 · OpenList 5244 · 测试用 8081 |
| 测试 | `.\mvnw.cmd test`（8 个） |

## 六、其他待办

- [ ] 「重新刮削」按钮（现在只能 `curl -X POST .../api/scan?reset=true`）
- [ ] 轮播无缝循环
- [ ] 小屏顶栏（搜索框 272px）
- [ ] 识别失败队列 + 手动纠正（M2 入口）