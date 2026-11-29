# 网盘影视墙（类「网易爆米花」）技术方案 · Java + AI

> 目标：接入网盘 → 扫描影视资源 → 自动识别并刮削海报/评分 → 影视墙 → 点开直接播放网盘原文件。
> 定位：个人学习项目（Java 后端 + AI 应用），不商用。

---

## 0. 一句话结论

**可行，而且是一个非常好的 Java + AI 练手项目**——但它是一个「四条链路拼起来」的系统，
难度分布极不均匀：

| 链路 | 难度 | 风险 | 说明 |
|---|---|---|---|
| 影视墙 UI / 数据建模 | ★★ | 低 | 纯 CRUD + 前端，最容易出成果 |
| 元数据刮削（海报/评分/简介） | ★★★ | 中 | TMDB 有正规 API，国内访问要代理；豆瓣 API 已关闭 |
| 网盘接入（列目录/取直链） | ★★★★ | **高** | 夸克无面向个人开发者的通用开放 API，社区方案会变 |
| 播放（浏览器里放网盘文件） | ★★★★★ | **最高** | 编码/容器/跨域/防盗链/限速，四座大山 |

**建议的破局方式：把「网盘」抽象成一个接口，第一版只实现「本地目录 + OpenList(WebDAV)」，
夸克做成可替换的 Provider。** 这样 80% 的代码（扫描、识别、影视墙、播放、AI）与网盘无关，
学习价值全在这里；网盘协议变了只换一个 adapter。

---

## 1. 「爆米花」到底做了什么

网易爆米花（Filmly）本质上把四件事串成了一条流水线：

1. **挂载**：直连百度/阿里/115 网盘，或通过 WebDAV/SMB 挂 OpenList（夸克、PikPak 走这条）。
2. **扫描**：遍历你指定的目录，筛出视频文件，解析文件名得到「片名 / 年份 / 季 / 集」。
3. **刮削**：拿解析结果去 TMDB 搜索，匹配到条目后拉取海报、背景图、简介、演员、评分，
   存进自己的库（并且跨设备同步，扫一次到处能看）。
4. **播放**：点播放时实时向网盘换取一个**带时效的直链**，播放器直接连网盘拉流
   （服务端只做 302 跳转，不过流量），所以能"原画质、不占本地硬盘"。

关键洞察：**它自己不做存储、不做转码、不做内容**，只做「索引 + 元数据 + 播放调度」。
这也是你这个项目应该做的范围。

---

## 2. 可行性逐项拆解

### 2.1 网盘接入（最大的不确定性）

夸克的情况要分清三层：

- **官方开放平台**：夸克近两年推出了面向 AI Agent / 合作方的官方 OAuth 接入
  （`open-api-drive.quark.cn`、`pan.quark.cn/open/v1/oauth/...`，官方还发了 Node 运行包/Skill），
  但它是**场景受限、需要申请/审核**的，不是"注册个开发者账号就能随便调网盘"的通用 API。
- **社区逆向的 Web 私有接口**：`pan.quark.cn` 的接口（cookie / refresh_token 鉴权），
  OpenList、QuarkPan、各类 auto-save 脚本走的都是这条。能用，但：
  - 接口和签名会变，refresh_token 会过期；
  - 有设备指纹/风控，大批量扫目录、频繁取直链容易触发限流甚至风控；
  - 违反用户协议里"禁止自动化访问"的条款，**个人自用风险自担，别商用、别公开分享直链**。
- **OpenList / Alist 这层"网关"**：它已经把夸克、阿里、115、百度全部适配好了，
  对外提供 **WebDAV** 和 **HTTP API**，还能返回 `raw_url` 并做 302。
  **这是最省事、最稳的接入方式**——你不需要碰夸克协议，只需要会说 WebDAV。

> 结论：**第一版不要自己写夸克适配器。** 让用户（你自己）跑一个 OpenList，
> 你的 Java 服务通过 WebDAV 挂它。等核心功能跑通、有余力了，再写一个 `QuarkProvider` 作为实验。

如果想让「正规 OAuth 接入」也成为学习内容：**阿里云盘开放平台**是有正式开发者平台、
OAuth2、接口文档和 SDK 的，拿它练"标准三方授权"最合适，比逆向夸克健康得多。

### 2.2 元数据与评分（可行，注意数据源）

| 数据源 | 状态 | 评价 |
|---|---|---|
| **TMDB** | 官方 API，免费申请 key，有中文 | **首选**。海报/背景/简介/演员/评分/剧集齐全 |
| 豆瓣 | 官方 API 2022 年已关闭 | 只能爬页面，反爬 + 法律风险，**别作为主链路** |
| Bangumi | 有公开 API | 番剧/动画补位很好 |
| OMDb / IMDb | 有 API | 评分补位 |
| 猫眼/时光 | 无公开稳定 API | 不建议 |

两个现实问题：
1. **国内访问 `api.themoviedb.org` / `image.tmdb.org` 不稳定**。解决：后端配代理，
   并且**把海报下载到本地缓存**（别让前端直接 hotlink 国外图床，影视墙会一直转圈）。
2. **豆瓣评分**：如果一定要显示，做成"可选插件 + 缓存 + 失败降级"，别让它阻塞主流程。

### 2.3 影视墙（纯工程，没难度）

就是 `media_item` 表 + 分页/筛选 + 前端瀑布流。想做得像爆米花，重点在：
海报比例统一（2:3）、悬停浮层、继续观看、按类型/年份/评分分组、骨架屏加载。

### 2.4 播放（最容易被低估）

这是决定项目"能不能用"的地方，四个坑按顺序踩：

1. **防盗链 / 鉴权头**。网盘直链常常校验 `User-Agent`、`Referer`。
   浏览器 `<video src>` **无法自定义请求头**，所以「后端 302 到夸克直链」在浏览器里大概率 403。
   - 原生播放器（Infuse/VidHub/ExoPlayer）可以设头，所以爆米花那类 App 能直连；
   - **Web 端要么用后端代理流（带 Range 支持），要么改用服务端签名过的中转地址**。
2. **编码/容器**。浏览器只稳定支持 MP4(H.264/AAC)。网盘里的资源大量是 MKV / H.265 / TrueHD / 10bit，
   浏览器直接放不了 → 需要 ffmpeg 转码（CPU 爆炸）或 HLS 切片。
   **策略：先探测媒体信息，能直放就直放，不能就提示"用外部播放器打开"，转码作为可选功能。**
3. **Range 请求与拖动进度条**。代理流必须正确实现 `Range` / `206` / `Content-Range`，
   否则不能拖进度、不能断点续传。
4. **限速**。免费账号高峰期限速，这不是代码能解决的，UI 上要能感知（缓冲提示、码率选择）。

**给你的建议**：Web 端主打「H.264 MP4 直放 + 其余交给外部播放器」，
把 ffmpeg HLS 转码放在最后一个 milestone 当加分项。

### 2.5 合规

- 只处理**你自己网盘里你自己拥有/有权访问的文件**；
- 不提供搜索/下载他人资源的功能（那是另一个性质的产品）；
- 不缓存、不转存、不传播受版权保护的内容；
- 逆向接口仅个人学习使用。

---

## 3. GitHub 同类项目盘点（以及"能抄什么"）

| 项目 | 语言 | 定位 | 对你的价值 |
|---|---|---|---|
| [OpenList](https://github.com/OpenListTeam/OpenList)（Alist 社区 fork） | Go | 多云盘聚合网关，WebDAV + 302 | **直接当基础设施用**。它就是你的 `StorageProvider`，省掉全部网盘适配 |
| [onelist](https://github.com/msterzhang/onelist) | Go · 1.5k★ | "类似 Emby，专注刮削 Alist 聚合网盘形成影视媒体库" | **最接近你目标的产品原型**。看它的"扫描→TMDB 匹配→海报墙→网页播放"闭环（2024 年后停更，读思路即可） |
| [MoviePilot](https://github.com/jxxghp/MoviePilot) | Python · 12k★ | NAS 媒体库自动化：订阅/搜索/下载/整理/刮削，v3 内置 AI Agent + MCP 端点 | **架构与 AI 的最佳参考**。看它怎么把 LLM 塞进"识别"环节（AI识别增强插件）、怎么做插件化 |
| [TinyMediaManager](https://gitlab.com/tinyMediaManager/tinyMediaManager) | **Java** | 老牌刮削器（Swing），输出 NFO 给 Kodi/Emby/Jellyfin | **唯一的 Java 同赛道代码库**。它的文件名解析规则、多源匹配、手动纠正流程，直接决定你的识别模块设计 |
| [SmartStrm](https://smartstrm.github.io) | — | 生成 STRM 文件 + 302 代理 + TMDB 识别 + Webhook | 看"STRM 快捷方式"这套思路：用 1KB 文本文件骗过媒体服务器 |
| [MediaWarp](https://github.com/AkimioJR/MediaWarp) | Go | Emby/Jellyfin/飞牛的前置反代，让 STRM 走 302 | 看播放链路怎么做到"流量不过服务器" |
| [Jellyfin](https://github.com/jellyfin/jellyfin) | C# | 开源媒体服务器 | 学它的库扫描模型、API 设计、进度同步（语言不同但设计可抄） |
| [movie-mcp](https://www.npmjs.com/package/movie-mcp) | TS | AI 电影整理 MCP：脏文件名解析 + 无需 key 的元数据 + RAG | AI 侧的最小可行参考 |
| 网易爆米花 / VidHub / Infuse | 闭源 | 产品对标 | 只抄交互，不抄实现 |

### 它们的共性做法（也是你要做的）

```
存储适配层  →  扫描器  →  识别器(规则+搜索)  →  元数据入库  →  影视墙  →  播放调度
   WebDAV      遍历/增量      正则 + TMDB         SQLite/PG      Web/App     302 或代理
```

三个反复出现的工程决策，值得直接照抄：

1. **STRM / 302 而不是下载**：媒体库只存"指针"，播放时才换直链。
2. **识别是分级的**：正则先解析 → TMDB 搜索打分 → 低置信度进"待人工确认"队列。
   没人能 100% 自动识别，产品体验的关键是**让人能一键改对**。
3. **元数据落库而不是每次现查**：扫描一次，之后都读本地库；否则影视墙每次打开都在等 API。

---

## 4. 推荐技术栈

| 层 | 选型 | 理由 |
|---|---|---|
| 语言 | **Java 21**（或 25） | 虚拟线程对"扫描时大量并发 IO"是降维打击 |
| 框架 | **Spring Boot 3.5.x** | 生态最全、资料最多；想追新可上 Boot 4 |
| AI | **Spring AI 1.1.x** | `ChatClient` + 结构化输出 + `@Tool` 函数调用 + MCP，Java 侧最正统 |
| 数据库 | **PostgreSQL + pgvector** | 关系数据 + 向量检索一个库搞定；本地玩也可 SQLite |
| 迁移 | Flyway | 表结构可演进 |
| 缓存 | Caffeine（本地）/ Redis（可选） | TMDB 响应、直链（直链有时效，TTL 要短） |
| HTTP | `RestClient` / `WebClient` | 调 TMDB、OpenList |
| 前端 | **Vue 3 + Vite**（或 React） | 影视墙要好看，别用 Thymeleaf 为难自己 |
| 媒体 | ffprobe / ffmpeg（可选） | 探测编码；转码放最后 |
| 部署 | Docker Compose | postgres + backend + frontend + openlist 一键起 |

> 不建议第一版做 JavaFX 桌面端：影视墙的排版、动效、移动端适配，Web 技术快 10 倍。
> 真想要"桌面 App"，最后用 Tauri 套壳即可。

---

## 5. 架构设计

### 5.1 模块划分（单体，按包分层，别一上来微服务）

```
com.yourname.filmly
├── storage/          StorageProvider 抽象 + WebDAV/Local/Quark 实现
├── scan/             目录遍历、增量扫描、文件→MediaFile
├── recognize/        文件名解析、候选生成、置信度、人工纠正
├── metadata/         TMDB/Bangumi 客户端、海报下载与本地缓存
├── library/          MediaItem 聚合、影视墙查询、分组
├── playback/         直链签发、302/代理、Range、进度上报
├── ai/               Spring AI：识别兜底、语义搜索、Agent 工具
└── common/           配置、异常、分页
```

### 5.2 核心接口（这是整个项目的骨架）

```java
public interface StorageProvider {
    String id();                                   // "openlist" / "local" / "quark"
    List<RemoteFile> list(String path);            // 列目录（分页）
    RemoteFile stat(String path);
    PlayTarget resolve(String path);               // 换取可播放地址（含过期时间/请求头）
}

public record PlayTarget(String url, Map<String,String> headers, Instant expiresAt, boolean directPlay) {}

public interface MetadataProvider {
    Optional<MediaMeta> search(Query q);           // 片名 + 年份 + 类型
    Optional<MediaMeta> detail(String providerId);
}
```

`resolve()` 返回的是「URL + 必须附加的请求头 + 过期时间」，
播放层再决定是 302 还是自己代理——**把"能不能直连"变成数据，而不是写死在代码里**。

### 5.3 数据模型（最小集）

```sql
account(id, provider, credential_json, status, created_at)
library(id, name, account_id, root_path, last_scan_at)

media_item(id, type, tmdb_id, title, original_title, year, overview,
           poster_path, backdrop_path, rating_tmdb, rating_douban,
           runtime, genres, status, confidence)          -- status: MATCHED/UNMATCHED/IGNORED

media_file(id, media_item_id, path, size, mtime, resolution, codec,
           season, episode, remote_file_id)

play_progress(user_id, media_file_id, position_ms, duration_ms, updated_at)
recognize_log(id, raw_name, parsed_json, candidates_json, chosen_id, confidence, source)
```

`recognize_log` 是**AI 的燃料**：每次人工纠正都是一条高质量样本，
后面做 few-shot 提示词、做规则消歧、做微调都靠它。

### 5.4 扫描 + 识别流水线

```
遍历目录（虚拟线程池，IO 密集）
   ↓ 过滤扩展名 + 大小 > 100MB + 排除 sample/trailer
增量判断（path + size + mtime 未变则跳过）
   ↓
规则解析：正则剥掉 [压制组] 1080p BluRay x264 DTS 中字
   ↓ 得到 candidate(title, year, season, episode)
TMDB 搜索 → 候选打分（标题相似度 + 年份 + 类型 + 流行度）
   ↓ 分数 > 阈值 → 直接入库
   ↓ 分数灰区 → LLM 结构化判定（输入候选列表，输出 JSON）
   ↓ 仍不确定 → 进 UNMATCHED 队列，前端可一键搜索/手选
```

并发要点：TMDB 调用用 `Semaphore(4~8)` 限流，虚拟线程负责等待；
所有 API 响应落缓存；扫描任务要能中断、能续跑（记录 checkpoint）。

### 5.5 播放链路

```
GET /api/play/{fileId}
  → PlaybackService: 校验权限、取 storage.resolve()
  → mode=302  : 302 Location=直链（仅当目标客户端能带鉴权头时用）
  → mode=proxy: 后端转发，透传 Range/206，按需注入 UA/Referer
  → 返回 ticket（短期 JWT），前端 <video src="/stream/{ticket}">
```

浏览器端：`<video>` + hls.js（如果需要 HLS）。
直放失败时给一个「用本地播放器打开」的按钮（生成 `potplayer://` / `vlc://` 链接），
这是最省事、体验也不差的兜底。

---

## 6. AI 用在哪（按性价比排序）

| # | 场景 | 做法 | 价值 | 难度 |
|---|---|---|---|---|
| 1 | **脏文件名识别** | 规则解析 → 候选 → LLM 结构化输出 `{title, year, type, season, episode, confidence}`；用 `recognize_log` 做 few-shot | ★★★★★ 直接决定影视墙准不准 | 低 |
| 2 | **自然语言找片** | 影片简介/标题做 embedding → pgvector；"找一部讲时间循环的科幻片" | ★★★★ 很出彩，演示效果好 | 中 |
| 3 | **Agent 操作媒体库** | Spring AI `@Tool`：`searchLibrary` / `addToWatchlist` / `getUnwatched` / `scanLibrary`；"这季没看完的剧有哪些" | ★★★★ 最能体现"Agent 技术栈" | 中 |
| 4 | **语义去重/合并** | 同一部片多个版本（1080p/4K/导演剪辑版）判定为同一 MediaItem | ★★★ 实用但可先用规则 | 中 |
| 5 | **海报兜底/多模态** | TMDB 无匹配时，让多模态模型看截图或根据简介选候选 | ★★ 锦上添花 | 高 |
| 6 | **推荐** | 基于观看历史 + 简介向量的相似推荐 | ★★★ 好玩 | 中 |

**关键工程原则：AI 是「兜底 + 增强」，不是主链路。**
规则能 80% 搞定的事别调 LLM；LLM 只在低置信度时介入，并且**必须可降级**
（模型挂了，流程退回人工队列，而不是整个扫描失败）。

成本控制：按 `hash(规范化文件名)` 缓存识别结果；同目录同命名风格的批量请求合并；
简单任务用小模型，难的才上大模型。

---

## 7. 里程碑（每个都能独立跑起来）

### M0 · 一周内看到影视墙（最重要）
- 本地目录 Provider + 手写 20 个文件的解析 + TMDB 刮削 + 海报墙 + `<video>` 直放 mp4
- **目标：先爽到。** 没有这个正反馈，后面全是苦力活。

### M1 · 接上网盘
- Docker 起 OpenList，挂夸克；实现 `WebDAVProvider`
- 增量扫描、任务进度（SSE 推送）、扫描结果统计
- 302 播放跑通；跑不通就上代理流

### M2 · 识别做准 + AI 介入
- 规则解析器完善（覆盖常见压制组命名）
- UNMATCHED 队列 + 前端手动纠正 → 写 `recognize_log`
- LLM 兜底识别 + 置信度 + few-shot
- 语义搜索（pgvector）

### M3 · 剧集 + 体验
- 剧集/季/集建模、继续观看、播放进度同步
- 移动端适配（PWA）、详情页、相似推荐
- Agent 对话入口（自然语言操作媒体库）

### M4 ·（可选加分）
- 媒体探测（ffprobe）+ HLS 转码
- 阿里云盘官方 OAuth Provider
- 夸克 Provider 实验

---

## 8. 坑清单（提前知道能省两周）

1. **别一上来写夸克适配器**。协议会变，你会把 80% 时间花在跟网盘斗智斗勇上。
2. **别让前端直接引 `image.tmdb.org`**。海报必须后端下载缓存，否则影视墙永远半张图。
3. **别用 302 糊弄浏览器**。浏览器设不了 UA/Referer，防盗链直接 403。
4. **别忘了 Range**。没有 206 就没有进度条，体验直接判死刑。
5. **MKV/H.265 在浏览器里放不了**是物理事实，不是 bug。要么转码，要么外部播放器。
6. **扫描要能断点续跑**。几千个文件扫到一半失败，不能从头再来。
7. **TMDB 要限流 + 缓存**。并发打满会被 429，而且国内网络更脆。
8. **识别结果要能一键改**。自动识别永远有 10% 错，产品力在"改起来有多快"。
9. **直链有时效**。别把直链存库当永久地址，每次播放现取。
10. **合规**。个人自用、不传播、不商用。

---

## 9. 参考

- 网易爆米花产品介绍（iPlaySoft）：https://www.iplaysoft.com/filmly.html
- 302 + STRM 直连播放原理（什么值得买）：https://post.smzdm.com/p/agg000q7/p2/
- OpenList（Alist 社区 fork）与 Alist 被出售事件：https://m.ithome.com/html/861275.htm
- onelist：https://github.com/msterzhang/onelist
- MoviePilot：https://github.com/jxxghp/MoviePilot
- MediaWarp：https://github.com/AkimioJR/MediaWarp
- SmartStrm：https://smartstrm.github.io
- 夸克 Web API 逆向手册（学习用，注意风险）：https://github.com/zhaocongqi/clouddrive-auto-save/blob/main/docs/quark_apis.md
- Spring AI 1.1 文档：https://spring-ai.spring-doc.cn/spring-ai/1.1.0/index.html