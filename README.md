# 小雪影视墙 · CineWall

> 把网盘里的电影整理成一面海报墙 —— 网盘扫描、自动刮削、本地播放。

一个自托管的「网盘影视墙」：接上你的网盘，它会把散落在各处的影片扫出来、识别成正规条目、配上海报和简介，排成一面墙；点开就能用本机播放器播放，并记住你看到哪儿。

技术栈：**Spring Boot 3.5 + Java 21 + Vue 3**，单端口部署（前端打包进后端 jar）。

![影视墙](docs/wall.png)

<p align="center">
  <img src="docs/detail-page.png" width="49%" />
  <img src="docs/recent-watched.png" width="49%" />
</p>

## 它能做什么

| 能力 | 说明 |
|---|---|
| **扫描网盘** | 通过 OpenList 的 WebDAV 遍历目录，自动过滤课程/备份/聊天记录等非影视目录 |
| **识别片名** | 文件名 → 目录名 → TMDB 检索 → 打分；能处理 `[BeanSub] xxx S01E01`、`19、xxx`、`大染坊.4K` 这类脏名字 |
| **刮削元数据** | 海报、横版剧照、评分、简介、类型、上映年份 |
| **AI 兜底**（可选） | 规则认不出来时，用大模型还原片名（支持 OpenAI 兼容接口 / Ollama，Key 加密存本地） |
| **分季展示** | 自动从 `S01/`、`第二季`、`Season 3` 这类目录推断季号，按季分页 |
| **本地播放** | 调用本机 mpv 播放（4K / HDR / MKV / H.265 / 内封字幕全支持），浏览器只负责界面 |
| **观看记录** | 记录进度并续播，首页展示「最近观看」 |
| **深浅主题** | 深色 / 浅色切换，跟随系统色不闪屏 |
| **手动纠正** | 识别错了可以在详情页输入正确片名重新刮削 |
| **AI 片库管家** | 多工具 Agent：自动分析认不出的条目，给出片名建议和置信度，**确认后**才写入并回读校验 |
| **AI 找剧** | 用一句话从自己片库里找片（"找几部 8 分以上的科幻片"），或问片库问题（"我一共多少部剧集"） |

## 为什么播放要交给 mpv

浏览器只能解 `mp4 + H.264`，而网盘里的影视资源大量是 `mkv + H.265 + 多音轨 + 内封字幕`——**换任何网页播放器都没用，缺的是解码器**。

所以这个项目的思路是：**Web 做界面，mpv 做解码**。后端拼一个本地代理地址交给 mpv，mpv 从后端拉流（支持 Range，可拖进度条）。

## 快速开始

### 方式一：Windows 免安装包（推荐普通用户）

到 [Releases](https://github.com/xue20051110/cinewall/releases) 下载 `cinewall-x.y.z-windows.zip`，解压后：

1. 双击 `start.bat`（自带 Java 运行时，不用装 JDK）
2. 浏览器自动打开 `http://localhost:8080`
3. 按包里的 `使用说明.txt` 配置 OpenList 地址、TMDB Key、mpv 路径

> 播放需要本机安装 [mpv](https://mpv.io/installation/)，程序会检测并提示。

### 方式二：从源码运行（开发者）

#### 1. 前置条件

- JDK 21+、Maven（或直接用仓库里的 `mvnw`）
- [OpenList](https://github.com/OpenListTeam/OpenList)（把夸克/阿里/115 等挂载成 WebDAV）
- [TMDB API Key](https://www.themoviedb.org/settings/api)（免费申请）
- [mpv](https://mpv.io/installation/) 或 [mpv.net](https://github.com/mpvnet-player/mpv.net)（本地播放器）

#### 2. 配置

复制一份环境变量（或在 IDE 的运行配置里填）：

```bash
# 网盘
CINEWALL_STORAGE_TYPE=webdav
CINEWALL_WEBDAV_URL=http://127.0.0.1:5244/dav/%E5%A4%B8%E5%85%8B   # /dav/夸克
CINEWALL_WEBDAV_USERNAME=admin
CINEWALL_WEBDAV_PASSWORD=123456

# 元数据（国内访问 TMDB 需要代理）
TMDB_API_KEY=你的key
TMDB_PROXY_HOST=127.0.0.1
TMDB_PROXY_PORT=7890

# 本地播放器
PLAYER_COMMAND=D:\tools\mpv\mpv.exe
```

### 3. 运行

```bash
mvnw.cmd spring-boot:run      # Windows
./mvnw spring-boot:run        # macOS / Linux
```

打开 <http://localhost:8080>，点「扫描」。

> 前端已经打包进 `src/main/resources/static`，不需要单独起前端服务。
> 改前端代码时：`cd frontend && npm install && npm run build`。

### 4. 打成 Windows 免安装包

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\package-windows.ps1
```

产物在 `dist\cinewall-<版本>-windows.zip`（约 100MB，含精简 JRE）。
脚本会构建 jar、用 `jlink` 裁出最小运行时、附上配置模板和 `start.bat`。

## 扫描是怎么工作的

```
点「扫描」
  ├─ 可选：先执行 scripts/restart-openlist.ps1（清掉 OpenList 的目录缓存）
  ├─ 遍历 WebDAV（跳过备份/课程/回收站等目录）
  ├─ 内容过滤：判断"这像不像影视作品"（体积、年份、分辨率、集号…）
  ├─ 识别：文件名 → 目录候选 → TMDB 多查询召回 → 打分 → 可选 AI 兜底
  ├─ 落库：按 TMDB id 聚合，同目录剧集合并成一部
  └─ 收尾：合并重复条目、回填季号、并行下载海报
```

识别优先级（权重从高到低）：**文件名 → 就近目录 → 更远目录 → 挂载名**。分数接近时用 TMDB 热度裁决；标题几乎完全一致时不允许被热度推翻。

## 项目结构

```
src/main/java/com/cinewall/
  storage/     存储抽象（本地 / WebDAV）与 URL 编解码
  scan/        文件名解析、目录候选、内容过滤、花絮识别
  metadata/    TMDB 客户端、匹配打分、海报下载
  ai/          Spring AI 兜底（OpenAI 兼容 / Ollama），Key 加密存储
  library/     扫描编排、条目聚合、观看记录
  playback/    流代理（Range）、本地播放器调起
  web/         对外接口
frontend/      Vue 3 前端（构建产物进 static/）
scripts/       辅助脚本（重启 OpenList、聚焦窗口）
docs/          架构说明与截图
```

## 主要接口

| 接口 | 用途 |
|---|---|
| `POST /api/scan?async=true` | 扫描（异步，配合 `/api/scan/status` 显示进度） |
| `GET /api/library` | 影视墙数据 |
| `GET /api/media/{id}` | 详情（含文件列表、季集） |
| `POST /api/media/{id}/rematch?title=` | 手动指定片名重新刮削 |
| `POST /api/play/{fileId}/external` | 用本机播放器打开（自动续播） |
| `GET /api/history` | 最近观看 |
| `POST /api/agent/plan?itemId=` | AI 给出修复建议（不写库） |
| `POST /api/agent/apply?...` | 用户确认后写入并校验 |
| `POST /api/agent/chat` | AI 找剧 / 问片库 |
| `GET /api/agent/eval` | 检索召回率自检 |
| `GET /api/stream/{fileId}` | 视频流（支持 Range） |

## 已知边界

- **播放依赖本机播放器**：后端和 mpv 必须在同一台机器；手机端目前看不了（浏览器解不了 mkv/h265）
- **元数据依赖 TMDB**：国内需要代理；TMDB 没有的条目会显示占位图，可用「手动修改」纠正
- **图形字幕（PGS）**：播放器能放，但网页端无法显示/切换
- **OpenList 目录缓存**：网盘新加的文件可能看不到，重启 OpenList 即可（扫描前可自动执行）

## 路线图

- [ ] 字幕与外挂音轨选择（探测 mkv 内封流）
- [ ] mkv → HLS 重封装，让浏览器也能播（手机端）
- [ ] 多网盘（百度/阿里/115）统一取流层
- [ ] Docker 镜像

## 免责声明

本项目只做**本地界面与整理**，不提供、不存储、不分发任何影视资源。请仅用于管理你自己合法拥有的文件。

## License

[MIT](LICENSE)