# WHPU Pocket — AGENTS.md

本文件面向进入本仓库的 AI 协作者，记录**长期生效的协作原则、项目边界、架构红线与发布流程**。短期任务进度与阶段验收见 `docs/` 和 Git/PR 历史，不在此堆积临时待办。

---

## 1. 最高优先级协作原则（Discussion-First）

1. **执行前必须先参与讨论**：接到需求、改动想法或新问题时，先结合代码现状做只读分析，给出清晰判断、可选方案与取舍建议，与用户充分讨论对齐，不得跳过讨论直接动手。
2. **未获明确「执行」指令前严禁动手**：在用户明确说明开始执行之前，**不允许进行任何文件写入/修改、新建分支、提交、打包、安装或发版操作**（仅允许只读检查代码、文档与 Git 状态以支撑讨论）。

---

## 2. 项目定位与上游边界

- **定位**：武汉轻工大学非官方校园助手 Android 客户端（`WHPU Pocket`）。
- **与母项目 ZZUPocket 的关系**：本项目早期基于 [ZZUPocket](https://github.com/3beuml/ZZUPocket) 演进，仅因同属相近教务体系以减少接口接入摸索；**必须保留根目录 `LICENSE` 中的 MIT 许可证与原版权声明，但前端 UI、交互体验与产品设计逻辑完全独立演进，不需要迁就或依赖母项目**。
- **工程标识**：
  - `applicationId`: `com.whpupocket.app`（代码与 Android `namespace` 沿用 `com.zzupocket.app`）
  - 工具链：Kotlin `2.0.21`、AGP `8.7.3`、Gradle `8.9`、JDK `17`、`minSdk = 31`（Android 12+）、`compileSdk / targetSdk = 36`
- **代码分区**：
  - **活跃业务**：`data/whpu/`、`data/update/`、`data/db/`、`data/prefs/`、`data/repo/`、`domain/`、`dnd/`、`focus/`、`ui/`（含 `ui/widget/`）
  - **历史保留代码**：`data/auth/`、`data/eas/`、`data/ecard/`、`data/gms/`、`data/lib/`、`data/room/`、`data/work/` 为原郑大模块，无明确需求不改动也不误删。
- **仓库外同级目录**（位于上级工作区，切勿误提交进本仓库）：
  - `../WHPU-releases/v<版本>/`：各版本正式签名 APK、`mapping.txt` 与 `SHA256SUMS.txt` 归档
  - `../WHPU-signing/`：本地发布签名密钥（`keystore.properties` 已 gitignore）

---

## 3. 架构、隐私与测试红线

- **核心选型**：单模块手动 DI 容器 [AppGraph.kt](app/src/main/java/com/zzupocket/app/core/AppGraph.kt)；网络层使用裸 OkHttp + `kotlinx.serialization`；桌面小组件坚持 `AppWidgetProvider + RemoteViews + XML`（不迁移 Glance）。
- **数据库兼容**：Room 当前为 v10（[AppDatabase.kt](app/src/main/java/com/zzupocket/app/data/db/AppDatabase.kt)），**严禁破坏既有 `1→10` 迁移链**；WHPU 成绩/考试/校园卡/电费离线快照统一复用 `kv_cache` 与指针关联。
- **隐私与业务边界**：
  - **无自建后端**，数据仅在设备与学校官方服务之间直连流动；不接入统计 SDK、崩溃上报或广告。
  - 登录由用户在内置官方网页完成，**严禁在代码、日志、测试或文档中写入/记录真实账号密码、Token、学号或个人房间号**。
  - 原生接口只做只读查询；预约、取消、签到、续借、缴费及验证码操作由用户本人完成，不做自动抢座、自动签到或验证码绕过。
  - 网络或解析失败时**必须保留已有本地离线缓存**，不可清空或用不完整数据覆盖。
- **测试契约保护**：改动 UI 文案或控件结构前，必须核对 `app/src/androidTest/`（特别是 `WhpuLoginPageErrorTest`、`WhpuElectricityScreenTest`、`ClassDndStatusScreenTest`、`CampusServicePageErrorTest`）依赖的可访问性文本与 `internal` 签名。

---

## 4. Git 与 PR 协作规范

- **禁止直接向 `main` 提交或推送功能/修复代码**，所有改动走分支 + PR 流程。
- **标准步骤**：
  1. 在讨论达成一致并获得用户明确执行指令后，从最新 `main` 拉取语义化分支：`feat/<topic>`、`fix/<topic>`、`refactor/<topic>`、`docs/<topic>`。
  2. 在分支上完成实现、补充/更新单元测试并跑通校验命令。
  3. 推送分支并通过 `gh pr create` 创建**中文 Pull Request**（简明写清背景、核心变更与验证结果）。
  4. 自检与测试无误后，由 AI 直接协助合并（`gh pr merge --merge --delete-branch`）并同步本地 `main`，保留清晰的 PR 合并历史。

---

## 5. UI 设计与流畅度基线（活规范）

> 本节记录当前全应用统一的视觉与性能基线，新页面与重构默认遵循；若未来整体视觉方案迭代，同步更新本节。

- **三风格可切换美学引擎**（[Theme.kt](app/src/main/java/com/zzupocket/app/ui/theme/Theme.kt)、[UiPrefsStore.kt](app/src/main/java/com/zzupocket/app/data/prefs/UiPrefsStore.kt)、[GlassCard.kt](app/src/main/java/com/zzupocket/app/ui/components/GlassCard.kt)、[InstrumentWidgets.kt](app/src/main/java/com/zzupocket/app/ui/components/InstrumentWidgets.kt)）：
  - 全应用通过 `LocalVisualStyle` 驱动三种可实时切换的视觉风格，并完整兼容 Material You 动态取色与预设主题：
    - `TACTILE`（**硬件原子 · 默认**）：工业精密仪器感，哑光实体卡片、刻度电费表盘、翻页考试倒计时、60 刻度机械番茄表盘与高对比信号色点缀。
    - `FLUID`（**流体光感**）：柔和动态氛围光晕（`AmbientAtmosphereLayer`）、柔光磨砂玻璃卡片、流体悬浮胶囊与呼吸渐进光环。
    - `EDITORIAL`（**瑞士极简**）：高留白杂志排版、极细建筑分隔线、克制单色层级与清晰字号反差。
- **信息架构与跟手物理交互**：
  - 底部 4 Tab：`此刻` / `课表` / `校园` / `专注`，独立 `设置` 从「此刻」与「校园」顶栏右上角进入；底部栏由 [AdaptiveBottomDock.kt](app/src/main/java/com/zzupocket/app/ui/nav/AdaptiveBottomDock.kt) 渲染，支持**横滑切换 Tab**、弹簧滑动药丸与触觉反馈。
  - 核心交互统一使用 [TactileMotion.kt](app/src/main/java/com/zzupocket/app/ui/components/TactileMotion.kt) 中的 `bouncyClickable`（按压微缩 + 物理弹簧回弹 + 轻触觉）与 [SharedTransitionSupport.kt](app/src/main/java/com/zzupocket/app/ui/components/SharedTransitionSupport.kt)（`SharedTransitionLayout` + `sharedBoundsIfAvailable`，测试单独挂载时安全降级）。
- **课表与番茄钟基线**：
  - 课表页采用极简顶部（`第X周 周Y` + 日期 + 右侧四图标）、左侧堆叠节次时间、默认 `CourseTextMode.NAME_TEACHER_ROOM`（课名 + 老师 + `@地点`）、右侧悬浮「回到本周」书签，并支持「周网格 / 当日流」一键切换。
  - 番茄钟支持空闲态沿圆环手指拖曳调时（5 分钟吸附步进 + 轻触觉）与快捷时长预设。
- **排版、复用与流畅度红线**：
  - 余额、电费、GPA、分数、时间轴、节次钟点与倒计时统一使用 `tabular()`（`fontFeatureSettings = "tnum"`）。
  - 二级页优先复用 `AppTopBar`、`GlassCard`、`GroupedListCard`、`GroupedActionRow`、`TintedIconBadge`、`StatusPill`、`EmptyStateCard`、`InlineMessageBanner`。
  - 列表内卡片禁止叠加高开销硬件阴影；动效优先走 `graphicsLayer`；排序/过滤/分组放入 `remember` / `derivedStateOf` 或 ViewModel；`LazyColumn` 须提供稳定 `key`。
- **内置 WebView**：学校登录与服务页保持 `useWideViewPort`、`loadWithOverviewMode`、`imePadding()`、`WebViewVhFix` 与 `WebViewOverlayClampFix`，避免视口塌陷与弹窗裁切。

---

## 6. 构建、测试、真机安装与发版流程

所有 Gradle 命令在 `WHPU-campus/` 目录执行：

```powershell
# 日常开发与 PR 前校验（全量单测 + Debug 构建 + 仪器测试编译）
.\gradlew.bat --no-daemon --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin

# 正式签名 Release 构建（含 lintVitalRelease 与 R8 压缩）
.\gradlew.bat --no-daemon --max-workers=2 :app:assembleRelease
```

- **真机安装规范**：若已连接设备（`adb devices`）装有正式签名版 `com.whpupocket.app`，**禁止卸载重装 Debug 包**（会清空用户真实课表/成绩/校园卡缓存）；应打包 Release APK 后执行 `adb install -r` 无损覆盖升级。
- **发版标准流程（Release Checklist）**（仅在对应 PR 已合并至 `main` 后执行）：
  1. 在 [app/build.gradle.kts](app/build.gradle.kts) 严格递增 `versionCode`（`+1`）并更新 `versionName`。
  2. 跑通全量单测与 `:app:assembleRelease`（含 `lintVitalRelease`）。
  3. 归档 `WHPU-Pocket-<版本>.apk`、`mapping.txt`、`SHA256SUMS.txt` 至 `../WHPU-releases/v<版本>/`。
  4. 用真实文件字节数、SHA-256 及**清晰分条的多行更新说明 `notes`** 更新 [release/latest.json](release/latest.json)。
  5. 提交发版变更、创建附注标签 `v<版本>` 并推送 `main` 与标签。
  6. 通过 `gh release create` 发布 GitHub Release（附带 APK 与 `SHA256SUMS.txt`）。
  7. 若检查更新源包含 jsDelivr 等长缓存 CDN，发版后主动触发对应 purge 刷新缓存。
