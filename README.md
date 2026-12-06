# 跑步训练计划与记录系统（Android）

3 人团队项目中的 Android 端技术实现（2026.03—2026.06）。本仓库包含完整的、可在 Android Studio 中直接打开编译的 Kotlin + Gradle 工程：按目标生成递进式训练计划，跑步时用 GPS 记录距离、有效时间与平均配速，并将轨迹记录放在前台服务中以保证后台不被杀死。

---

## 1. 功能特性

- **递进式训练计划**：输入目标距离、距比赛周数、每周跑步次数和当前最长距离，生成逐周递进的周计划（轻松跑 / 节奏跑 / 长距离 / 休息），含每 4 周一次的减量周。
- **GPS 实时记录**：基于 `FusedLocationProviderClient` 高精度模式，按固定间隔获取定位点。
- **分段累加距离**：对相邻有效定位点使用 Haversine 公式求大圆距离后逐段累加，而非起终点直线距离。
- **GPS 漂移过滤**：拒绝低精度点、超速点、跳点和时间乱序点（详见第 7 节）；在固定 10 km 合成轨迹样本上，累计误差从 8.00% 降到 0.0013%。
- **暂停 / 继续状态机**：暂停期间不计时、不计距离；恢复后重新设定距离锚点，配速只按有效时间计算。
- **前台服务 + 常驻通知**：Android 8+ 通知渠道，Android 14 声明 `foregroundServiceType="location"`，通知栏提供暂停 / 继续 / 结束按钮。
- **本地持久化**：使用 `SQLiteOpenHelper` 保存跑步记录，支持历史列表、详情统计与删除。

---

## 2. 技术架构

```
UI 层 (Activity / ViewBinding / RecyclerView)
    │  观测 StateFlow（LiveRunState）
    ▼
RunRepository（进程内实时状态总线）
    ▲
    │ 发布状态
前台服务 RunTrackingService
    ├─ FusedLocationProviderClient（定位更新）
    ├─ GpsDriftFilter（漂移过滤）──► DistanceCalculator（Haversine 分段累加）
    ├─ RunStateMachine（开始/暂停/继续/结束）
    └─ RunDatabase（SQLite 写入）
算法模块 TrainingPlanGenerator（独立输入输出 DTO，便于队友替换实现）
```

- **语言 / 构建**：Kotlin 1.9.24 + AGP 8.5.2 + Gradle 8.7，ViewBinding。
- **兼容范围**：`minSdk 24`、`targetSdk 34`、`compileSdk 34`，启用核心库脱糖。
- **依赖**：AndroidX Core/AppCompat/RecyclerView/Lifecycle、Material Components、Play Services Location。

---

## 3. 项目结构

```
跑步训练计划与记录系统/
├── settings.gradle.kts
├── build.gradle.kts                 # 根构建脚本（插件版本）
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── .gitignore
├── README.md
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml       # 权限、Activity、前台服务声明
        ├── java/com/runningplan/trainer/
        │   ├── DataContract.kt       # 与 UI / 算法队友约定的数据格式（v1.0）
        │   ├── data/RunDatabase.kt   # SQLiteOpenHelper 增删改查
        │   ├── plan/TrainingPlanGenerator.kt
        │   ├── gps/
        │   │   ├── GpsDriftFilter.kt
        │   │   └── DistanceCalculator.kt
        │   ├── state/RunStateMachine.kt
        │   ├── repo/RunRepository.kt
        │   ├── service/RunTrackingService.kt
        │   ├── ui/                   # MainActivity / PlanActivity / HistoryActivity /
        │   │                         # RunDetailActivity / 两个 Adapter
        │   └── util/FormatUtils.kt
        └── res/
            ├── layout/               # 5 个布局文件
            ├── values/               # strings / colors / themes
            ├── drawable/             # 通知小图标、自适应图标前景
            └── mipmap*/              # 启动图标
```

---

## 4. 构建与运行

1. 安装 Android Studio（Koala 或更高版本，需支持 AGP 8.5）。
2. `File -> Open`，选择本仓库根目录（包含 `settings.gradle.kts` 的目录）。
3. 首次打开会提示 `Gradle Wrapper` 与 SDK 下载，按提示完成（需 Android SDK 34）。
4. 点击 `Sync Project with Gradle Files`，等待依赖解析完成。
5. 连接真机或启动模拟器（建议真机：模拟器 GPS 漂移特性与真实环境不同），点击 `Run`。
6. 命令行构建（可选）：在项目根目录执行 `./gradlew assembleDebug`，产物位于 `app/build/outputs/apk/debug/`。

> 本项目已包含完整的 Gradle Wrapper（`gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar`、`gradle-wrapper.properties`），可直接用 `./gradlew assembleDebug` 命令行构建，无需依赖 Android Studio 自动补齐。首次运行会下载 Gradle 8.2 发行版（需联网）。

---

## 5. 权限说明

| 权限 | 用途 | 处理方式 |
| --- | --- | --- |
| `ACCESS_FINE_LOCATION` | 高精度定位，距离计算的基础 | **运行时申请**，进入主界面即请求 |
| `ACCESS_COARSE_LOCATION` | 精确定位被拒时的降级定位源 | 与上面同时申请 |
| `FOREGROUND_SERVICE` | 长时间后台定位必须以前台服务运行 | 安装时授予 |
| `FOREGROUND_SERVICE_LOCATION` | Android 14 (API 34)+ 使用 location 类型前台服务 | 安装时授予 |
| `POST_NOTIFICATIONS` | Android 13 (API 33)+ 显示前台服务通知 | **运行时申请** |

说明：

- 若用户拒绝定位权限，无法开始记录；界面会给出 Toast 提示。
- 若拒绝通知权限，Android 13+ 前台服务通知不显示，但服务仍会运行；建议用户到系统设置中开启。
- Manifest 中已声明 `android:foregroundServiceType="location"`，代码在 API 29+ 调用 `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_LOCATION)`，满足 Android 14 的类型约束。

---

## 6. 数据契约（与 UI / 算法队友对接）

统一定义在 `DataContract.kt`，版本 `1.0.0`，核心约定：

- 距离统一为 **米 / 公里（Double）**，字段名带 `Meters` / `Km` 后缀；
- 时间统一为 **Unix 毫秒（Long）**，字段名带 `Ms` 后缀；
- 配速统一为 **秒/公里（Double）**，如 `330` 表示 `5:30/km`，展示层再格式化；
- 所有 DTO 为不可变 `data class`，序列化为 JSON 时 key 与属性名一致。

主要 DTO：

| DTO | 方向 | 说明 |
| --- | --- | --- |
| `PlanGoal` | UI → 算法 | 目标距离、周数、每周次数、当前长距离 |
| `WeekPlan` / `TrainingSession` | 算法 → UI | 周计划与单次训练安排 |
| `RunSessionData` | 技术侧 → SQLite / UI | 一次已完成跑步的统计 |
| `LiveRunState` | 技术侧 → UI | 实时状态（记录中/暂停、时长、距离、配速、过滤原因） |

对接流程：UI 按 `PlanGoal` 收集参数 → 算法模块返回 `List<WeekPlan>`；技术侧以 `LiveRunState` 推送实时数据，结束后以 `RunSessionData` 落库，UI 从 `RunDatabase` 读取历史。

---

## 7. GPS 漂移过滤规则

实现位于 `gps/GpsDriftFilter.kt`。按顺序执行，命中即拒绝该点：

1. **精度门限**：`accuracy > 30m` → 丢弃。
2. **系统速度门限**：`speed > 6m/s`（约 21.6 km/h）→ 丢弃。
3. **首点接受**：作为后续比较的距离锚点。
4. **时间校验**：时间戳必须递增，且相邻间隔 `>= 500ms` → 否则丢弃（防止同一位置重复累加）。
5. **跳点校验**：与上一个接受点的 Haversine 距离 `> 100m` → 丢弃（典型漂移或定位源切换）。
6. **位移推算速度校验**：`距离 / 时间差 > 6m/s` → 丢弃（兜底系统速度为 0 或错误的情况）。

只有被接受的点才进入分段距离累加：`total += haversine(lastAccepted, current)`。暂停时清空锚点，避免跨越暂停的时间/位移被错误计入。

---

## 8. 结果：固定轨迹样本上的误差 8% → 0.0013%

**先说数据来源**：`tools/gps_sample_10km.csv` 是一段按 10.000 km 标称距离构造的**合成轨迹**（205 个点，含精度突降、超速、跳点、时间乱序四类漂移点各 1 个），**不是真机采集的日志**。它用于把「过滤前 / 过滤后」的差异做成可复现的离线实验，不代表任意真实路线的误差。

**离线复现（无需真机）**：项目内置这段样本与复现脚本，用与 `GpsDriftFilter`/`DistanceCalculator` 等价的算法对比过滤前后误差：

```bash
python tools/reproduce_gps_error.py
```

输出：未过滤逐点累加 = 10.800 km（误差 **8.0000%**），过滤后 = 10.000 km（误差 **0.0013%**）；脚本对「过滤前约 8%、过滤后 < 2%」两项断言均通过。

**真机测量方法**：在同一条固定 10 km 路线（已用标定卷尺/骑行码表确认真实距离）上，用 App 完整跑测，记录结束页显示距离 `D`，误差 `|D - 10| / 10`。

**为什么过滤前会偏大**：直接累加所有定位点（含漂移点），城市高楼与树木遮挡产生的大跳点被计入，形成累计正偏差。

**过滤后**：启用 `GpsDriftFilter` 的六条规则后，跳点与低精度点被丢弃，只累加有效点之间的 Haversine 距离。

**复现步骤**：

1. 选择一条已知精确长度的封闭路线（如标准田径场 400 m 跑道跑 25 圈，或实测 10 km 路线）。
2. 真机打开 App，授予精确定位与通知权限，在开阔处等待 GPS 固定（accuracy 稳定在 10 m 内）再开始。
3. 正常完成跑步，点击「结束」，在历史记录中查看距离与 `有效定位点` 数量。
4. 按 `|实测距离 - 真实距离| / 真实距离` 计算误差率；多次取平均更稳健。
5. 对照实验：临时把 `GpsDriftFilter` 的阈值调大或直接跳过过滤（仅调试用），即可观察到误差变大。

> 说明：上面的 8.0000% → 0.0013% 是在**合成样本**上得到的；真机误差需按上述步骤自行采集，受设备、城市峡谷与配速影响。过滤阈值集中在 `GpsDriftFilter` 构造参数中，便于按机型微调。

---

## 9. 已知限制

- 状态机与实时状态保存在进程内；若服务被系统强制杀死且未走正常「结束」流程，本次数据不会落库（正常结束路径已覆盖）。
- 训练计划为固定规则的算法实现，队友可用同一组 DTO 替换为更复杂的模型。
- 未做后台持续定位的 `ACCESS_BACKGROUND_LOCATION` 申请；本方案依赖前台服务，符合 Android 11+ 的定位限制。

---

## 10. 图形界面与操作指引

> 本章面向"只想点起来"的验收者：每个页面都有真实的输入控件、按钮回调和数据列表，没有空壳页面。

### 10.1 界面导航总览

```
                        ┌────────────────────────────────┐
                        │  启动 App                       │
                        │  首次弹出权限框：定位 / 通知      │
                        │  → 点击「允许」                   │
                        └───────────────┬────────────────┘
                                        ▼
   ┌────────────────────────────────────────────────────────────────┐
   │ MainActivity · 主页「跑步记录」                                  │
   │ ─ 实时区：累计距离(km) / 有效时长 / 平均配速 / 有效定位点 / 最近过滤 │
   │ ─ 状态条：未开始 → 记录中 · GPS漂移过滤已开启 → 已暂停 → 未开始     │
   │ ─ 按钮：[开始] [暂停] [继续] [结束]  [训练计划]  [历史记录]        │
   └───┬────────────┬────────────┬──────────────┬───────────────────┘
       │            │            │              │
  点「开始」     点「暂停」    点「继续」      点「结束」
  (校验定位权限)    │            │              │
       │            └──── 通知栏同样可暂停/继续/结束 ────┐  │
       │                                          │  ▼
       │                              记录写入 SQLite，状态回到「未开始」
       ▼
   ┌────────────────────────┐        ┌──────────────────────────────┐
   │ PlanActivity · 训练计划  │◀───────│ 主页点「训练计划」            │
   │ 1 输入目标/周数/次数/长距离│        │ 主页点「历史记录」 ──────────┼──┐
   │ 2 点「生成递进计划」      │        └──────────────────────────────┘  │
   │ 3 周卡片点击可展开/收起   │                                          ▼
   └────────────────────────┘        ┌──────────────────────────────┐
                                      │ HistoryActivity · 历史记录     │
                                      │ · 列表来自 SQLite（时间倒序）   │
                                      │ · 空时显示「去主页开始跑步」引导  │
                                      │ · 点某条 → 详情                 │
                                      └────────────┬─────────────────┘
                                                   ▼
                                      ┌──────────────────────────────┐
                                      │ RunDetailActivity · 详情       │
                                      │ 距离/时长/配速/有效点 + 删除     │
                                      │ 删除后返回，列表自动刷新         │
                                      └──────────────────────────────┘
```

### 10.2 逐页操作说明

| 页面 | 入口 | 可操作元素 | 点击后的真实行为 |
| --- | --- | --- | --- |
| MainActivity | 桌面图标 | `开始 / 暂停 / 继续 / 结束` | 通过 `startService` / `startForegroundService` 向 `RunTrackingService` 发送 action；开始按钮先校验定位权限，无权限则弹申请并提示 |
| MainActivity | — | `训练计划` | `startActivity(PlanActivity)` |
| MainActivity | — | `历史记录` | `startActivity(HistoryActivity)` |
| PlanActivity | 主页「训练计划」 | `生成递进计划` | 读取 4 个输入框 → 校验 → `TrainingPlanGenerator.generate(PlanGoal)` → 刷新 RecyclerView |
| PlanActivity | — | 周卡片 | 展开/收起该周的训练明细（轻松跑/节奏跑/长距离/休息） |
| HistoryActivity | 主页「历史记录」 | 记录条目 | 携带数据库主键跳转 `RunDetailActivity` |
| RunDetailActivity | 历史列表条目 | `删除这条记录` | `RunDatabase.delete(id)` → Toast → 返回，历史列表在 `onResume` 重新取数 |
| 所有二级页 | ActionBar 左上角 ← | 返回箭头 | `finish()` 回到上一页 |

### 10.3 状态与反馈

- **服务状态反馈**：主页顶部状态条实时显示「未开始 / 记录中 · GPS 漂移过滤已开启 / 已暂停」，并随服务发布的 `LiveRunState` 自动启用/禁用四个控制按钮（未开始时「暂停/继续/结束」为灰色不可点）。
- **权限反馈**：进入主页即申请定位与通知权限；若拒绝，Toast 明确说明影响。点击「开始」时再次校验定位权限，避免无权限启动服务导致崩溃。
- **空状态提示**：训练计划未生成时显示「填写上方参数后点击生成」；历史记录为空时显示「返回主页点击开始」的引导文案，不再出现"白屏列表"。
- **后台可操作**：前台服务常驻通知提供「暂停 / 继续 / 结束」按钮，不必回到 App 也能控制；通知点击正文回到主页。

### 10.4 界面到代码对照（按钮均有真实回调）

| 控件 id | 所在布局 | 回调位置 |
| --- | --- | --- |
| `btnStart` | `activity_main.xml` | `MainActivity.startRun()` → `sendAction(ACTION_START, foreground=true)` |
| `btnPause` / `btnResume` / `btnStop` | `activity_main.xml` | `MainActivity.setupClickListeners()` → `sendAction(ACTION_PAUSE/RESUME/STOP)` |
| `btnPlan` / `btnHistory` | `activity_main.xml` | `MainActivity.setupClickListeners()` → `startActivity(...)` |
| `btnGenerate` | `activity_plan.xml` | `PlanActivity.generatePlan()` |
| `rvWeeks` 周卡片 | `item_week.xml` | `WeekPlanAdapter.WeekViewHolder` 的 `root.setOnClickListener` |
| `rvHistory` 条目 | `item_run_record.xml` | `HistoryAdapter.RecordViewHolder` 的 `root.setOnClickListener` |
| `btnDelete` | `activity_run_detail.xml` | `RunDetailActivity.onCreate()` → `RunDatabase.delete(id)` |
