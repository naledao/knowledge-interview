# 安卓平板手写笔模式设计规划

> 本文档面向后续负责落地实现的开发 Agent，针对用户在**安卓平板上使用手写笔学习题库**的场景，基于当前 `Android/`（Java 17 + 纯 Android Framework，minSdk 24 / targetSdk 34）与 `frontend/`（内置于 `assets/www/`）的现有架构，规划一套低延迟、防误触、可直接落地的手写笔模式方案。

---

## 1. 使用场景与产品定位

### 1.1 典型学习场景
1. **题面批注与划重点**：浏览题目或答案时，用荧光笔高亮关键结论，用红/蓝笔在空白处圈画标记。
2. **算法推导与草稿演算**：在隐藏答案前先自己手写思路、画数据结构/架构草图、推导时间复杂度或代码执行过程。
3. **边读边写、自然翻页**：手写笔落笔即书写，手指依然可以自然滚动页面、点击展开答案或切换上下题，手掌搭在屏幕上不会误触涂鸦。

### 1.2 两种核心画布形态
在同一套手写笔模式中支持一键切换两种底板：
- **透明批注模式（默认）**：透明画布浮在当前知识题库 WebView 上方，直接对照题面圈画与演算。
- **草稿白板模式**：画布切换为柔和不透明/高遮罩底板（支持「护眼米白」「浅灰点阵格」），变成独立草稿纸，方便画图与长篇推导，且切换页面时可保留草稿内容。

---

## 2. 技术选型与架构设计

### 2.1 为什么选择“原生 Android Canvas 叠层”而非 WebView Canvas
- **精准的笔/指/橡皮区分**：原生 `MotionEvent` 可直接读取 `TOOL_TYPE_STYLUS`、`TOOL_TYPE_ERASER`、`TOOL_TYPE_FINGER` 与手写笔侧键（`BUTTON_STYLUS_PRIMARY`），天然实现**手掌防误触**与**“笔写手滑”**（手指事件直接返回 `false` 透传给底层 WebView）。
- **低延迟与真压感**：原生 `View` 支持读取 `MotionEvent.getHistoricalX/Y/Pressure`，避免 WebView Pointer Events 在部分平板 ROM 上延迟高、压感丢失或与页面滚动冲突的问题。
- **零第三方重依赖 & 安全边界清晰**：仅使用 Android SDK 原生 `Canvas` / `Path` / `Bitmap`，不增加 `build.gradle` 第三方库，也不向 WebView 注入不安全的 JS Bridge，沿用现有受限协议 `knowledgeinterview://settings/stylus`。

### 2.2 视图层级结构（`MainActivity.java`）
在 `MainActivity` 的根 `FrameLayout` 中按从底到顶叠加三层：
1. **底层**：`WebView`（知识题库页面）。
2. **中层**：`StylusCanvasView`（手写画布，关闭手写模式时 `GONE` 且不拦截任何事件）。
3. **顶层**：`StylusToolbarView`（可拖拽、可贴边折叠的悬浮工具栏，关闭手写模式时隐藏）。

### 2.3 推荐包结构（`Android/app/src/main/java/com/knowledgeinterview/android/stylus/`）

| 类名 | 职责 |
| --- | --- |
| `Stroke.java` | 矢量笔画数据模型：工具类型（钢笔/荧光笔）、颜色、基础粗细、采样点列表 `(x, y, pressure)` 及包围盒 `RectF`（加速橡皮擦命中检测与局部重绘） |
| `StylusCanvasView.java` | 核心画布视图：事件拦截与笔指分流、贝塞尔曲线平滑渲染、离屏 `Bitmap` 缓存、压感笔锋、撤销/重做栈、按笔画擦除、底板绘制（透明/米白/点阵） |
| `StylusToolbarView.java` | 悬浮工具条：工具切换、颜色/粗细选择、笔指模式切换、底板切换、撤销/重做/清空/关闭、支持拖拽移动与折叠成悬浮胶囊 |
| `StylusModeController.java` | 协调控制器：管理手写模式开关与配置持久化（`SharedPreferences`），衔接 `MainActivity` 生命周期与协议触发 |

---

## 3. 核心交互与功能规格

### 3.1 入口与触发方式
1. **网页顶栏入口（平板宽屏 + 手机窄屏全覆盖）**：
   - 协议地址：`knowledgeinterview://settings/stylus`（由 `MainActivity.shouldOverrideUrlLoading` 拦截并调用 `stylusController.toggle()`）。
   - `frontend/src/App.vue`：
     - **平板/宽屏（`> 760px`）**：在 `.header-actions` 中增加一个原生手写笔图标按钮（与现有的检查更新、服务器设置按钮同级，使用 `PenTool` 图标，仅 `isNativeAndroid` 显示），确保平板横竖屏下无需打开抽屉即可一键开启。
     - **窄屏（`≤ 760px`）**：同步在 `.mobile-nav` 中增加「手写笔模式」入口。
2. **返回键行为（`MainActivity.onBackPressed`）**：
   - 若当前处于**草稿白板模式**，按返回键优先退回透明模式或关闭手写模式；
   - 若处于**透明批注模式**，保持 WebView 正常后退逻辑，避免用户想返回上一页时误关手写工具条。
3. **可选增强——提笔感知**：
   - 在 `MainActivity.dispatchTouchEvent` 中监测到首次 `TOOL_TYPE_STYLUS` 事件且未开启手写模式时，可在底部弹出一次轻量提示（“检测到手写笔，点击开启手写模式”），避免每次打扰（可记忆用户选择）。

### 3.2 笔指分离与手掌防误触（核心体验）
提供两种输入模式（持久化保存在 `SharedPreferences`）：
- **仅手写笔绘制（默认推荐，专为平板学习设计）**：
  - `StylusCanvasView.onTouchEvent` 检查 `event.getToolType(actionIndex)`：
    - `TOOL_TYPE_STYLUS`：拦截并绘制当前选中的笔刷；若同时按下笔身侧键（`BUTTON_STYLUS_PRIMARY`），临时切换为橡皮擦，松开自动恢复原笔刷。
    - `TOOL_TYPE_ERASER`：自动切换为橡皮擦，无需手动点按钮。
    - `TOOL_TYPE_FINGER` / `TOOL_TYPE_UNKNOWN`：**直接返回 `false`**，事件完整透传给底层 `WebView`（手指可正常上下滑动页面、点击按钮、展开/收起答案；手掌误压时不会产生任何多余线条）。
- **笔与手指均可绘制（兼容无主动笔场景）**：
  - 手写笔与单指均可在画布书写，适合无压感电容笔或临时手指圈画；
  - 该模式下可在工具栏提供「锁定绘制 / 临时浏览」切换按钮，便于滚动页面。

### 3.3 悬浮工具栏（`StylusToolbarView`）
遵循平板人体工学与现有极简浅色风格（白底 `#FFFFFF`、`1dp` 浅灰边框 `#E2E8F0`、圆角 `18dp`、柔和阴影，动效复用 `MotionHelper`）：

| 分组 | 控件与交互说明 |
| --- | --- |
| **笔刷工具** | 1. **钢笔/圆珠笔**（默认，不透明清晰笔迹）<br>2. **荧光笔**（宽笔触、约 `32%` 透明度，适合划重点不遮挡文字）<br>3. **橡皮擦**（按笔画整条擦除，滑过即整笔消失，并支持撤销） |
| **颜色与粗细** | **5 个学习常用色**：墨黑 `#1E293B`、批注红 `#DC2626`、重点蓝 `#2563EB`、护眼绿 `#059669`、荧光黄 `#FACC15`（荧光笔默认选中黄色，钢笔默认选中墨黑/红）。<br>**3 档粗细**：细 / 中 / 粗（钢笔参考 `2dp / 3.5dp / 6dp`；荧光笔参考 `12dp / 18dp / 26dp`）。 |
| **画布控制** | **底板切换**：透明批注 ↔ 护眼米白(`#FDFCF8`) ↔ 点阵草稿纸。<br>**笔指开关**：「仅笔」/「笔+指」状态切换图标。 |
| **编辑操作** | **撤销** / **重做**（支持 ≥ 30 步，包含清空操作本身也可一键撤销！）；**清空画布**；**折叠/展开**（折叠为 `44dp` 悬浮圆钮，不挡视线）；**关闭手写模式**。 |
| **拖拽停靠** | 长按或拖动手柄可自由移动位置，松手后自动吸附到屏幕顶部/底部或左右边缘安全区内（避开状态栏与导航栏）。 |

---

## 4. 笔迹渲染、性能与状态策略

### 4.1 丝滑书写渲染实现
1. **历史点采集 + 贝塞尔平滑**：
   - 在 `ACTION_MOVE` 中遍历 `0 .. event.getHistorySize() - 1`，读取所有高频采样点；
   - 使用前一点与当前点的中点作为终点构造二阶贝塞尔曲线 `path.quadTo(lastX, lastY, midX, midY)`，彻底消除快速运笔时的折线棱角。
2. **轻压感笔锋**：
   - 读取 `event.getPressure()`，映射到 `[0.75, 1.35]` 倍率系数并与上一采样点做低通平滑滤波，防止部分设备压感跳变导致线条粗细抖动；对于恒返回 `0` 或 `1` 的无压感设备自动退化为均匀线宽。
3. **双缓冲离屏渲染**：
   - 维护一张与画布同尺寸的离屏 `Bitmap` 缓存所有已落笔的 `Stroke`；
   - 正在书写的新笔画直接绘制在 `onDraw` 顶层，仅调用局部 `invalidate(dirtyRect)`，`ACTION_UP` 时才合入离屏 `Bitmap`；撤销/擦除时从矢量 `List<Stroke>` 重建离屏缓存，确保 60/120Hz 平板屏流畅跟手。
4. **荧光笔不叠加变脏**：
   - 荧光笔使用圆头/平头描边（`Paint.Cap.ROUND`），同一笔路径作为一个完整 `Path` 绘制一次，避免逐段半透明叠加产生深色节点。

### 4.2 橡皮擦命中算法
- 采用**按笔画擦除（Object Eraser）**：滑动橡皮擦时，先用当前擦除点与 `Stroke.bounds`（外扩 `12dp` 容差）做粗筛，再计算点到笔画相邻采样点线段的最小距离；小于阈值即移除该 `Stroke` 并记入撤销栈，体验接近 GoodNotes / Samsung Notes。

### 4.3 路由切换与横竖屏适配
1. **横竖屏与分屏保护**：
   - 建议在 `AndroidManifest.xml` 中为 `MainActivity` 补充 `android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden"`（与 `AiActivity` 保持一致），防止平板旋转时 Activity 重建导致当前草稿和 WebView 状态丢失。
   - 尺寸变化时（`onSizeChanged`），自动重建离屏 `Bitmap` 并重绘现有矢量 `List<Stroke>`，同时将 `StylusToolbarView` 坐标钳制在新视口安全边界内。
2. **与双 Activity 保活兼容**：
   - 从 `MainActivity` 切换到 `AiActivity` 再切回时，因 `MainActivity` 保活，当前手写模式状态与草稿内容自动保留，不丢失。
3. **分阶段处理画布与页面滚动关系**：
   - **V1（本期必做）**：视口级画布。透明批注适合在当前视口快速圈画、推演；草稿白板可跨题常驻演算；提供一键清空（支持撤销）。
   - **V2（后续可扩展）**：基于 `Stroke` 矢量列表导出 PNG 截图到相册，或按题目 ID（`/questions/:id`）本地 JSON 持久化笔记。

---

## 5. 分阶段实施顺序与验收清单

### 实施顺序
1. **Phase 1（核心画布与入口打通）**：
   - 新建 `stylus/` 包下的 `Stroke.java`、`StylusCanvasView.java`、`StylusModeController.java`；
   - 实现贝塞尔平滑绘制、离屏缓存、**笔指分离（仅笔书写 + 手指透传 WebView）**、笔尾橡皮擦识别与撤销/重做；
   - 在 `MainActivity.java` 接入叠层容器与 `knowledgeinterview://settings/stylus` 协议，在 `AndroidManifest.xml` 补齐平板转屏配置；
   - 在 `frontend/src/App.vue` 新增平板顶栏与移动菜单的「手写笔」入口，重新构建并同步至 `Android/app/src/main/assets/www/`。
2. **Phase 2（悬浮工具栏与完整学习工具）**：
   - 实现 `StylusToolbarView.java`：钢笔/荧光笔/橡皮擦、5 色 + 3 档粗细、透明/米白/点阵底板切换、「仅笔/笔+指」切换、清空可撤销、拖拽吸附边缘与一键折叠；
   - 接入 `MotionHelper` 工具条入场/退场与按钮按压反馈，以及 `SharedPreferences` 记住用户上次的笔刷、颜色和笔指模式。
3. **Phase 3（可选增强）**：
   - 提笔自动感知轻提示；
   - 草稿导出为 PNG 图片保存到系统相册（适配 Android 10+ `MediaStore`）。

### 验收清单
- [ ] `Android` Gradle 构建通过，`frontend` 执行 `npm run build` 并同步至 `assets/www/` 无报错。
- [ ] 安卓平板宽屏（横屏/竖屏）顶栏可直接看到手写笔入口，手机端抽屉菜单可见入口，点击可顺滑开关手写模式。
- [ ] **笔指分离验证**：开启「仅笔书写」时，手写笔落笔流畅出墨且无明显折线；手指上下滑动可正常滚动题库页面、点击展开答案；手掌搭屏不产生误画。
- [ ] **工具功能验证**：钢笔、荧光笔（不遮挡底字）、按笔画橡皮擦（含手写笔物理橡皮/侧键）、撤销/重做、清空后撤销、透明/米白/点阵底板切换均正常。
- [ ] **工具条体验验证**：工具条支持拖拽贴边与折叠展开，不遮挡核心内容，在平板旋转横竖屏或分屏后位置仍在可视区域内且已有笔迹不丢失。
- [ ] **架构兼容性验证**：`MainActivity ↔ AiActivity` 来回切换时手写画布与 WebView 状态均正常保活；关闭手写模式后画布完全不拦截任何触控事件。