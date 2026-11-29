<div align="center">

# 小雪影视墙（CineWall）

**把网盘里的电影，变成一面属于你自己的影视墙。**

Java 21 · Spring Boot 3.5 · Vue 3 · Spring AI（规划中）

</div>

![影视墙](docs/wall.png)

> **当前进度：v0.1 · M0 已完成**
> 本地目录 → 文件名解析 → TMDB 刮削 → 海报墙 → 在线播放（支持拖动进度条）。
> 网盘接入（OpenList/WebDAV）在 M1，AI 识别与语义搜索在 M2。

---

## 这是什么

一个「网盘影视库」：扫描你网盘里的影视资源，自动识别片名、抓取海报和评分，
排成一面可以点开的影视墙，点开就能播放网盘里的原文件。

对标 [网易爆米花](https://www.iplaysoft.com/filmly.html) / VidHub / Infuse，
但**用 Java 写，并且把 AI 用在了识别环节**。

## 为什么又造一个

这个赛道 99% 是 Go / Python（OpenList、onelist、MoviePilot……），
Java 实现几乎空白；同时它又是一个特别适合练 **Spring Boot + Spring AI** 的靶子：
外部 API、文件扫描、并发 IO、缓存、流式传输、LLM 结构化输出、向量检索，全都能用上。

所以这个项目的定位是：**一个能真用的个人影视库，同时是一份 Java + AI 的实战样本。**

## 现在能做什么（M0）

- 扫描目录，递归识别视频文件，增量更新（path + size + mtime 未变则跳过）
- 文件名解析：`[诸神字幕组]流浪地球2.2023.2160p.HDR.国语中字.mkv` → `流浪地球2 / 2023`
- 剧集聚合：`三体.S01E01/E02/E03` 自动归到同一部剧，显示「共 3 集」
- TMDB 刮削：海报、横版剧照、简介、评分、原名（未配置 Key 时降级为本地解析 + 自动生成海报）
- 首页横版大图轮播：自动横向滚动，悬停暂停，点开进详情
- 海报本地缓存：不在前端直连 `image.tmdb.org`，影视墙不会一直转圈
- 在线播放：`Range` / `206` / `Content-Range` 全支持，能拖进度条
- 深色影视墙 UI，手机上也能用

## 快速开始

### 1. 环境

- **JDK 21+**（已在 JDK 21 / 25 上验证）；IDEA 里可以直接下载 JDK
- Node 18+（只有改前端时才需要）

### 2. 跑起来

```bash
# 拉几个示例视频（可选，也可以直接放自己的电影到 sample-media/）
pwsh scripts\fetch-sample-media.ps1

# 启动（Windows PowerShell 用 mvnw.cmd；Git Bash / macOS 用 ./mvnw）
mvnw.cmd spring-boot:run

# 浏览器打开 http://localhost:8080 ，点右上角「扫描媒体库」
```

### 3. 接 TMDB（可选，但强烈建议）

去 <https://www.themoviedb.org/settings/api> 免费申请一个 API Key（**选 v3 的 API Key**，不是 v4 Token），然后：

```powershell
$env:TMDB_API_KEY="你的key"

# 国内必须：Java 不读系统代理，要单独告诉它
$env:TMDB_PROXY_HOST="127.0.0.1"
$env:TMDB_PROXY_PORT="7890"      # 换成你自己的代理端口

mvnw.cmd spring-boot:run
```

重新扫描后，海报、简介、评分就都来了。

> **为什么浏览器能打开 TMDB，Java 却 connect timed out？**
> 因为 Java 默认不读 Windows 的「系统代理」，而浏览器/curl 会读。
> 所以这里没有让你配 JVM 参数，而是把它做成了配置项（`cinewall.tmdb.proxy-host/port`），
> 设置环境变量即可，代理同时作用于 TMDB 搜索和海报下载。
>
> 代理端口怎么找：Clash 一般是 7890，v2rayN 一般是 10808，看你的客户端「局域网/HTTP 代理」那一栏。

### 4. 接 OpenList（可选，网盘模式）

[OpenList](https://github.com/OpenListTeam/OpenList) 把夸克/阿里/115 等网盘统一成 WebDAV，
本项目只跟 WebDAV 打交道，不碰任何网盘私有协议。

```powershell
# 1) 下载 openlist-windows-amd64.zip 解压后启动
cd D:\tools\openlist
.\openlist.exe server          # 首次启动会打印 admin 初始密码

# 2) 在 http://127.0.0.1:5244 里添加存储（或用脚本）
pwsh scripts\setup-openlist.ps1 -Password "初始密码"

# 3) 让本项目走网盘模式
$env:CINEWALL_STORAGE_TYPE="webdav"
$env:CINEWALL_WEBDAV_URL="http://127.0.0.1:5244/dav"
$env:CINEWALL_WEBDAV_USERNAME="admin"
$env:CINEWALL_WEBDAV_PASSWORD="密码"
```

> 切换存储来源后，`MediaFile` 的 path 会从本地路径变成网盘路径，
> 所以**要先删掉 `data/` 重新扫描**，否则旧记录会和新记录重复。

### 5. 前端开发模式

```bash
cd frontend
npm install
npm run dev     # http://localhost:5173 ，/api 自动代理到 8080
```

`npm run build` 会把产物直接输出到 `src/main/resources/static`，之后 `mvn package` 就是单端口部署。

### 6. 在 IDEA 里开发

`File → Open` 选根目录 → 等 Maven 导入 → 运行 `CineWallApplication`。
Project SDK 选 21，`Settings → Editor → File Encodings` 全设 UTF-8（Windows 中文环境必须）。

## 架构

```
浏览器 (Vue 3)
    │  /api/library  /api/scan  /api/media/{id}  /api/stream/{id}
    ▼
Spring Boot
    ├── library   扫描 / 入库 / 影视墙查询
    ├── scan      文件名解析（规则版，M2 接 LLM）
    ├── metadata  TMDB 搜索 + 打分 + 海报下载/生成
    ├── playback  Range 流式播放（M1 换成网盘 302 / 代理）
    └── storage   ★ 待接入：StorageProvider（本地 / WebDAV / 夸克）
```

数据流：

```
遍历目录 → 过滤视频 → 解析文件名 → 元数据搜索打分 → MediaItem/MediaFile 入库 → 海报落盘 → 影视墙
```

### 数据模型

| 表 | 作用 |
|---|---|
| `media_item` | 一部电影或一部剧（标题、年份、简介、评分、海报、匹配状态、置信度） |
| `media_file` | 一个物理文件（路径、大小、mtime、季、集） |

## 技术选型

| 层 | 选型 | 说明 |
|---|---|---|
| 后端 | Spring Boot 3.5 / Java 21 | 虚拟线程后续用于扫描并发 |
| 数据库 | H2（M0）→ PostgreSQL（M1） | 开发期零依赖，后期换 PG + pgvector |
| 前端 | Vue 3 + Vite | 影视墙排版用 Web 技术快得多 |
| 元数据 | TMDB API | 中文支持好、有海报、有评分 |
| AI | Spring AI 1.1（M2 接入） | 结构化输出做识别兜底，`@Tool` 做 Agent |

## 路线图

- [x] **M0** 本地目录 + 解析 + TMDB + 海报墙 + 播放
- [ ] **M1** 接 OpenList（WebDAV），扫描网盘，302/代理播放
- [ ] **M2** LLM 识别兜底 + 手动纠正队列 + pgvector 语义搜索
- [ ] **M3** 剧集详情页、继续观看、移动端适配、Agent 对话框
- [ ] **M4**（可选）ffprobe 探测 + HLS 转码、阿里云盘官方 OAuth

## AI 用在哪

1. **脏文件名识别**（性价比最高）：规则先解析，`score` 落在灰区时才调 LLM 输出结构化 JSON；
   每次人工纠正写进 `recognize_log`，攒成 few-shot 样本。
2. **语义找片**：简介 embedding + pgvector，「找一部讲时间循环的科幻片」。
3. **Agent 操作媒体库**：`@Tool` 封装搜库、加想看、查未看完。

原则：**AI 只做兜底和增强，不做主链路**；模型挂了要能退回人工队列。

## 已知限制

- 浏览器只稳定支持 MP4(H.264/AAC)；MKV / H.265 放不了是物理事实，后续靠转码或外部播放器
- 未配置 TMDB Key 时，海报是自动生成的渐变图，评分/简介为空
- 夸克网盘尚未接入（M1 通过 OpenList，不碰私有协议）
- 暂未做用户体系，默认单用户本地使用

## 免责声明

本项目仅用于**管理和播放你自己拥有或有权访问的媒体文件**，不提供任何影视资源、
不提供资源搜索、不绕过任何网盘限制。请勿将本项目用于侵犯版权的用途。

## 致谢

- 影视元数据与图片来自 [TMDB](https://www.themoviedb.org/)。
  *This product uses the TMDB API but is not endorsed or certified by TMDB.*
- 网盘接入方案参考 [OpenList](https://github.com/OpenListTeam/OpenList)（AGPL-3.0，本项目仅通过 HTTP/WebDAV 调用，不包含其代码）

## License

[Apache-2.0](LICENSE)

---

## English

CineWall is a self-hosted **cloud-drive movie wall** written in Java:
scan your library, parse messy filenames, fetch metadata from TMDB, render a poster wall,
and stream the original files with HTTP Range support.

Planned: OpenList/WebDAV storage backend, LLM-assisted recognition, and semantic search
via Spring AI + pgvector.

> Status: v0.1 (M0). Local folders only; netdisk integration is next.

```bash
pwsh scripts\fetch-sample-media.ps1
mvnw.cmd spring-boot:run   # http://localhost:8080
```