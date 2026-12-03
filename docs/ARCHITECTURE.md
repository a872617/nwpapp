# 架构与代码地图

## 1. 整体结构

```
Android 壳（Java，约 73KB）
├─ assets/index.html      ← 整个 App 的界面与业务（单文件，内联 CSS/JS）
├─ assets/bridge.js       ← 极少量桥接
└─ 原生能力（JavascriptInterface "Android"）
   ├─ 页面热更新：checkHot / checkUpdate / fetchPlain / hotViaWebView …
   ├─ 数据云同步：cloudPut / cloudGet（GitHub Contents API）
   ├─ 文件：saveFile（下载/NWP）、ShareProvider（转发）、UpdateProvider（装 APK）
   └─ 自动化：AutoInstallService（静默装更新包）
```

页面自己不做任何网络请求（避免 CORS 与证书问题），**所有网络都走 Java 桥**。

## 2. 页面（index.html）分区

单 `<script>` 内按功能块排列，从上到下大致是：

| 区块 | 关键函数 / 变量 | 说明 |
| --- | --- | --- |
| 常量 | `KEY="ji_tai_zhang_v3"`、`TKEY`、`SNAP_KEY`、`CUR_VER` | 本地存储键名、版本号 |
| 记录读写 | `load()` / `save(a)` / `addRecord()` / `editRecord()` / `render()` | 主台账数据 |
| 报表 | `buildReport()` / `buildReportHTML()` / `buildReportHTMLPortrait()` / `generateImage()` / `generatePortraitImage()` | 横版/竖版 A4 |
| 图片预览 | `openImgViewer()` / `ivZoom()` / `ivRotate()` | 双指缩放、旋转 |
| 回收箱 | `loadTrash()` / `saveTrash()` / `trashPut()` / `updateTrashBar()` | 30 天自动清理 |
| 备份快照 | `loadSnaps()` / `saveSnaps()` / `createBackup()` / `restoreBackup()` | 最多 30 份 |
| 账户 | `accInit()` / `accList()` / `accSaveList()` / `accIdOf()` / `accSwitch()` / `accNew()` / `doRename()` / `accDel()` | 账户隔离、id 派生 |
| 密码 | `pwHash()` / `pwEnc()` / `pwDec()` / `accSetPw()` | 单向哈希校验 + 可逆串供管理员查看 |
| 管理员 | `ensureAdmin()` / `openAdm()` / `renderAdmList()` / `admSetPw()` / `admToggle()` | 用户管理界面 |
| 云同步 | `cloudQueue()` / `cloudPayload()` / `cloudPull()` / `__onCloudPut` / `__onCloudGet` | 数据文件上下行 |
| 账户清单同步 | `accPushIndex()` / `accPushNow()` / `accMergeIndex()` / `delMap()` / `markDeleted()` | 账户列表 + 墓碑 |
| 热更新回调 | `__onHot(v)` / `__onHotLog` / `__onHotNone` / `__onHotFail` | Java 回调入口 |

### 账户 id 规则

`accIdOf(name)` = `"a" + djb2(name).toString(36)`。**同名即同一个账户**，跨设备靠它对齐。
改名 = 换 id：会迁移本地键、给旧 id 写删除墓碑。

### localStorage 键

| 键 | 含义 |
| --- | --- |
| `nwp_accs` | 账户列表 `[{id,name,pw,pwRaw,pwTs,admin,admTs,ts}]` |
| `nwp_cur` | 当前账户 id |
| `nwp_acc_del` | 删除墓碑 `{id: delTs}` |
| `nwp_first_sync` | 首次启动同步标记 |
| `nwp_repmode` | 报表模式 `land` / `port` |
| `ji_tai_zhang_v3__<id>` | 该账户的台账记录 |
| `ji_tai_zhang_trash_v1__<id>` | 该账户的回收箱 |
| `ji_tai_zhang_snapshots__<id>` | 该账户的备份快照 |
| `nwp_acc_ts__<id>` | 该账户最后一次本地改动时间戳（判断谁覆盖谁） |

## 3. Java 侧（MainActivity）

- 内嵌 `WebView` + 自定义 `WebViewClient`，页面从 `assets` 或本地缓存目录读取（`openAssetOrCached`）。
- 缓存页版本高于 asset 时用缓存页，反之删缓存回退。
- `Bridge`（`@JavascriptInterface`）暴露给页面，类名就叫 `Android`。

### 热更新（checkHot）

1. 并发跑三条通道，谁先返回「版本更高且可解析」的页面就用谁：
   - `https://raw.githubusercontent.com/a872617/nwpapp/main/index.html`（带 ETag，无变化回 304）
   - `https://cdn.jsdelivr.net/gh/a872617/nwpapp@main/index.html`（分支缓存很旧，常被跳过）
   - `https://gh-proxy.com/https://raw.githubusercontent.com/...`（代理兜底）
2. 版本比较用 `grabVer()` 抓页面里的 `var CUR_VER`，`cmpVerLocal` 比大小。
3. 结果：写出缓存 → `__onHot(v)` → 页面弹「应用已更新 / 确定」→ `location.reload()`。

### 云数据（cloudPut / cloudGet）

- 走 GitHub Contents API，仓库 `a872617/nwpdata`（私有）。
- 路径 `data/<id>.json`；先 GET 取 `sha` 再 PUT；`data/__accounts.json` 存账户清单。
- 令牌内置在 `MainActivity.GH_TOKEN`（撤销后需重新发版 APK）。

## 4. 数据流

```
录入/编辑/删除
   └─ save(a) → localStorage[KEY__id] → cloudQueue() 900ms 防抖
                                   └─ Android.cloudPut(id, payload)
                                            └─ GitHub PUT data/<id>.json
启动 / 切账户
   └─ Android.cloudGet("__accounts") → accMergeIndex() 合并账户清单+墓碑
   └─ Android.cloudGet(id) → __onCloudGet()：远程 ts 更大才整份覆盖本地并 render()
```

## 5. 已知限制（改代码前必读）

- 冲突策略是「整份覆盖」，两台设备同时改同一账户会丢一边的改动。
- 云端文件按 id 存，id 由名字派生，**改名等于换账户**。
- 页面在 App 里只能靠热更新升级；原生能力（Java）变化必须重新出 APK。
- 密码是可逆存储（管理员要看），不是安全级加密。
