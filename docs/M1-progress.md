# M1 进度存档（2026-11-29 暂停）

> 明天从这里接着做。所有代码已提交，工作区干净。

## 一、今天完成了什么

| 阶段 | 内容 | 提交 |
|---|---|---|
| M0 | 扫描 / 文件名解析 / TMDB 刮削 / 海报墙 / Range 播放 | `e8a5bbf` |
| UI | 改名「小雪影视墙」、上黑下紫渐变、发光搜索框、横版剧照轮播 | `59a53e4` · `c1a9908` · `5f7409c` |
| 修复 | Java 不读系统代理 → TMDB 走不通；改为 `TMDB_PROXY_HOST/PORT` 配置 | `223c84c` |
| 重构 | 抽出 `StorageProvider`，扫描不再直接依赖本地文件系统 | `cd6c2a8` |

**当前可用状态**：13 部示例影片，全部 MATCHED，海报 + 横版剧照 + 评分齐全，能播。

## 二、卡在哪：OpenList 下载

- 目标：`D:\tools\openlist`（绿色版，不装服务、不写注册表）
- 版本：`v4.2.10` · `openlist-windows-amd64.zip` · 57.2 MB
- 已下载：**24.1 MB**（在 `%TEMP%\openlist-windows-amd64.zip`，支持断点续传）

三条路都试过：

| 方式 | 结果 |
|---|---|
| 直连 GitHub | 能下，但只有 ~40 KB/s（约 25 分钟） |
| `curl -x 127.0.0.1:7890` | ❌ `schannel: failed to receive handshake`（curl 的 Windows TLS 走代理失败） |
| `ghfast.top` 镜像 | ❌ 连接超时 |

### 明天的第一步（三选一）

1. **浏览器下载（最推荐）**
   浏览器走系统代理，通常几 MB/s，直接点：
   https://github.com/OpenListTeam/OpenList/releases/download/v4.2.10/openlist-windows-amd64.zip
   下完解压到 `D:\tools\openlist`。

2. **让我用 .NET 走代理下**（绕开 curl 的 schannel 问题）
   `Invoke-WebRequest -Proxy http://127.0.0.1:7890 -Uri <上面的 URL> -OutFile <路径>`

3. **继续断点续传**（不折腾，但要等）
   直连 + `curl -C -`，约 20 分钟。

### 下完之后

```powershell
cd D:\tools\openlist
.\openlist.exe server      # 首次启动会打印 admin 初始密码
```

浏览器打开 <http://127.0.0.1:5244>，登录后：
**管理 → 存储 → 添加 → 驱动选「本机存储」→ 挂载路径 `/示例` → 根文件夹 `D:\code\film-play\sample-media`**

然后验证 WebDAV 能列目录：

```powershell
curl.exe -u "admin:密码" -X PROPFIND "http://127.0.0.1:5244/dav/" -H "Depth: 1"
```

## 三、接下来要写的代码

1. **`WebDavStorageProvider`**（约 200 行）
   PROPFIND 列目录 + 解析 XML，配置项 `cinewall.webdav.url / username / password`
2. **播放链路改造**
   `StreamController` 改为 `storage.resolve(path)`；直链要带 UA/Referer → 后端代理转发（保留 Range）
3. **换真夸克**
   OpenList 里挂夸克 → 重新扫描 → 暴露真实问题（限速、直链时效、命名混乱）

## 四、环境备忘

| 项 | 值 |
|---|---|
| JDK | 25.0.3（项目编译目标 21） |
| Maven | 3.9.4（有 `mvnw.cmd`） |
| Node | 24.21.0 |
| Docker / WSL / Python | ❌ 都没有 |
| 代理 | Clash `127.0.0.1:7890` |
| TMDB Key | 已配在 IDEA 环境变量里（**不要提交到 git**） |
| 启动 | IDEA 运行 `CineWallApplication`，或 `java -jar target\cinewall-0.1.0-SNAPSHOT.jar` |
| 端口 | 应用 8080 · OpenList 5244 |

## 五、已知待办（不急）

- [ ] 「重新刮削」按钮（现在换 key / 换数据源要删 `data/`）
- [ ] 轮播无缝循环（现在滚到底会跳回开头）
- [ ] 移动端顶栏（搜索框 272px，小屏可能偏宽）
- [ ] 识别失败队列 + 手动纠正（M2 的入口）