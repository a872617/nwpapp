# nwpapp · 实作数据管理

车间机台台账 App 的页面托管与工程存档。

- **`index.html`**：线上页面，App 热更新只拉这一个文件（改动即上线，慎改）
- **`docs/`**：项目文档 —— 架构、同步机制、构建发布、变更历史、后续规划
- **`source/web/`**：页面源码存档（与根目录 index.html 同源）
- **`source/android/`**：Android 壳工程（Java / Manifest / 资源 / 构建脚本，令牌已置空）

## 从这里开始

1. [docs/README.md](docs/README.md) — 项目总览
2. [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — 架构与代码地图
3. [docs/构建与发布.md](docs/构建与发布.md) — 改页面 / 打包 APK / 版本号
4. [docs/同步机制.md](docs/同步机制.md) — 账户清单、数据同步、权限
5. [docs/CHANGELOG.md](docs/CHANGELOG.md) — 每版改了什么、踩坑清单
6. [docs/后续规划.md](docs/后续规划.md) — 复制新工作组 / 待做功能

> 数据仓库是同账号下的 **私有仓库 `nwpdata`**，不在本仓库内。
> 本仓库 `source/` 为公开存档，内置令牌已替换为占位符，打包前需自行填回。
