# 从「面试题库」向「个人通用知识库」转型设计规划

> 本文档面向后续负责落地实现的开发 Agent，基于当前 `backend/`、`frontend/`、`Android/` 及 `knowledge-organize.md` 的实际代码与表结构，规划一套**平滑兼容现有数据、分阶段去面试化并补齐通用知识库核心能力**的改造方案。

---

## 1. 现状诊断：为什么当前项目与“面试”强关联

1. **品牌与全端文案强绑定「面试 / 题库 / 刷题」**
   - **Android 端**：应用名称为 `面试知识库`（`strings.xml`），安装权限提示写着「面试知识库」，`AiActivity` 顶栏返回按钮叫 `‹ 题库`。
   - **Web 前端**：站点标题与 Logo 为 `知识题库`，搜索框提示为 `搜索题库` / `搜索知识点、面试题`，搜索结果类型直接标注 `面试问题`（`SearchView.vue`），404 页写着 `面试问题`，详情页正文标题为 `参考答案` 并默认带刷题语义的 `随机一题` / `再来一题`。
2. **内容模型与交互局限于单一「问答（Q&A）」形态**
   - 现有三层结构为 `Category（分类）→ Topic（主题）→ Question（问题 + 参考答案）`。
   - 通用个人知识库不仅包含问答，更大量包含**概念笔记、技术文档/原理讲解、操作指南、踩坑复盘、速查清单（Cheat Sheet）、读书/课程笔记**。
   - 现有 MCP 整理规范（`backend/src/main/resources/prompts/knowledge-organize.md`）要求 AI 将资料全部拆成「独立问题 + 参考答案」，导致非问答类资料被迫扭曲成问句。
3. **缺少通用个人知识库的高频组织能力**
   - 仅有单树状 `分类 → 主题`，缺少**标签（Tags）**跨领域归类、**收藏/置顶**重点内容、**条目类型（笔记/问答/速查/踩坑）**区分，以及长文档阅读所需的**目录大纲（TOC）**。

---

## 2. 转型目标与兼容性红线

### 2.1 产品新定位
将项目重塑为 **「个人通用知识库（知识空间）」**：
- 以 **「领域分类（Category）→ 知识专题（Topic）→ 知识条目（Entry/Note）」** 为主干，辅以 **标签（Tag）** 横向串联。
- 既支持**沉浸式阅读通用笔记/指南/清单**，也无缝兼容**原有自测问答卡片（仅问答类型启用“隐藏/显示解析”自测模式）**。
- 保留并强化 **AI + MCP 协作整理** 的核心特色，让 AI 能按资料性质自动沉淀为笔记、速查表、复盘或问答卡。

### 2.2 兼容性红线（执行 Agent 必须遵守）
1. **禁止破坏存量数据**：数据库演进必须通过 Flyway 增量脚本（`V5+`）完成，禁止删表、重命名现有核心表（`knowledge_category`、`knowledge_topic`、`knowledge_question`）或丢弃既有 `question_text` / `answer_text` 数据。
2. **禁止修改 Android `applicationId`**：`Android/app/build.gradle` 中的 `com.knowledgeinterview.android` 与 `UpdateApkProvider` 必须保留，确保老版本可直接覆盖升级安装，仅更新用户可见的 `app_name` 与界面文案。
3. **API 与 MCP 向前兼容**：保留现有 `/questions/:id` 路由（或新增 `/entries/:id` 并将 `/questions/:id` 自动重定向）以及现有 MCP 工具名与参数，增量扩展可选参数，避免已有书签与 AI 客户端脚本失效。

---

## 3. 统一术语与心智模型映射

| 维度 | 改造前（面试题库） | 改造后（个人通用知识库） |
| --- | --- | --- |
| 产品 / 应用名 | 知识题库 / 面试知识库 | **个人知识库**（或简称 **知识库**，副标：个人知识空间） |
| 一级目录 | 知识分类（Category） | **知识领域 / 分类**（Category，保持简洁） |
| 二级目录 | 题目 / 学习主题（Topic） | **专题 / 笔记本**（Topic） |
| 三级内容 | 面试问题 + 参考答案（Question） | **知识条目 / 笔记**（Entry：标题 + 正文；支持区分「笔记 / 问答 / 速查 / 复盘」） |
| 详情页正文区 | 参考答案（默认带隐藏/显示答案） | 笔记/速查/复盘：**直接呈现「知识内容」**；问答类型：**可选开启「自测遮罩」** |
| 随机探索 | 随机一题 / 再来一题 | **随手回顾 / 换一篇**（知识漫游，适合温故知新） |
| 搜索提示与类型 | 搜索题库 / 面试问题 | **搜索知识库** / 类型标签：`分类`、`专题`、`笔记`（或按条目类型显示） |

---

## 4. 分层改造方案

### 4.1 Phase 1：全端去面试化与 AI 整理规范升级（零数据库破坏，优先落地）

1. **前端文案与交互重塑（`frontend/src/`）**
   - `App.vue` & `router/index.ts`：品牌名改为「知识库 / 个人知识库」，搜索占位改为「搜索知识库」/「输入条目 ID」；路由标题改为「条目详情」。
   - `HomeView.vue`：Hero 标语改为个人知识空间定位，搜索占位去掉「面试题」，「随机一题」改为「随手回顾」；「最近更新」直接定位为最近沉淀的笔记/条目。
   - `TopicDetailView.vue`：列表标题由「知识问题」改为「专题内容 / 知识条目」，弱化“第 N 题”的刷题感。
   - `QuestionDetailView.vue`：正文区标题由「参考答案」改为「内容详情 / 知识正文」；空内容提示改为「该条目尚未补充正文内容」；底部「再来一题」改为「随手回顾下一篇」；仅当用户主动点击「自测模式」或该条目为问答类型时，才提供遮罩折叠能力。
   - `SearchView.vue` & `NotFoundView.vue`：将 `kindLabels.question` 由 `面试问题` 改为 `知识条目`（或 `笔记`），标题改为「搜索知识库」，精确搜索提示去掉「面试题」。
   - `HtmlAnswerRenderer.vue`：`iframe title` 改为「交互式知识内容」。
2. **Android 端文案更新（`Android/`）**
   - `strings.xml`：`app_name` 改为 `个人知识库`（或 `知识库`）。
   - `AiActivity.java`：顶栏返回按钮由 `‹ 题库` 改为 `‹ 知识库`，代理错误提示改为「请返回知识库检查代理设置后重试」。
   - `MainActivity.java` & `AppUpdater.java`：弹窗副标题与安装权限提示统一替换为「个人知识库」。
3. **MCP 知识整理 Prompt 重写（`backend/src/main/resources/prompts/knowledge-organize.md`）**
   - 将定位从“面试题/问答整理”升级为**个人通用知识沉淀规范**。
   - 明确支持多类资料入库：
     - **概念/原理类**：标题用清晰主题句（如「TCP 三次握手与四次挥手机制」），不必强行写成问句；
     - **实践/指南/踩坑类**：按「背景/结论 → 步骤/排查 → 注意事项」组织；
     - **速查清单类**：用紧凑表格或分组代码块呈现；
     - **自测问答类**：保留「明确问题 + 清晰解答」结构。
   - 保留现有高质量 HTML 交互式内容生成规范与安全约束（浅色主题、响应式、无外链请求）。

### 4.2 Phase 2：通用知识库核心数据模型扩展（Flyway `V5` / `V6` + 后端 + MCP + 前端）

在保持原有表兼容的前提下，通过增量迁移补齐通用知识库必备元数据：

1. **扩展条目表 `knowledge_question`（`V5__extend_knowledge_entry_metadata.sql`）**
   - `entry_type VARCHAR(32) NOT NULL DEFAULT 'note'`：条目类型，枚举支持 `note`（知识笔记）、`qa`（自测问答）、`guide`（实践指南/踩坑）、`cheatsheet`（速查清单）。*注：存量数据可根据标题是否含问号或统一先设为 `note` / `qa`，确保零迁移风险。*
   - `summary VARCHAR(500) NULL`：简短摘要，用于列表卡片、搜索结果预览与 SEO/回顾。
   - `source_url VARCHAR(512) NULL`：知识来源链接（如官方文档、博客、论文出处）。
   - `starred TINYINT(1) NOT NULL DEFAULT 0`：是否收藏（星标）。
   - `pinned TINYINT(1) NOT NULL DEFAULT 0`：是否在专题内置顶。
   - 索引：`KEY idx_question_type (entry_type)`、`KEY idx_question_starred (starred, updated_at)`。

2. **新增标签体系（`V6__create_knowledge_tag.sql`）**
   - `knowledge_tag (id, name UNIQUE, color, created_at)`
   - `knowledge_entry_tag (entry_id, tag_id, PRIMARY KEY (entry_id, tag_id), KEY idx_tag_entry (tag_id, entry_id))`
   - 支持跨分类、跨专题横向打标（如 `高频`、`速查`、`踩坑`、`待整理`、`架构`）。

3. **后端 REST 与 MCP 工具增量扩展**
   - **MCP 工具**：`create_knowledge_question` / `update_knowledge_question` 新增可选参数 `entryType`、`summary`、`sourceUrl`、`tags`（全部可选，保证旧调用 100% 兼容）；新增 `list_knowledge_tags` 工具；搜索工具支持按 `entryType`、`tag`、`starred` 过滤。
   - **REST 接口**：
     - 列表与详情接口返回上述扩展字段；
     - 新增轻量写接口：`PATCH /api/knowledge/questions/{id}/star`（收藏开关）、`PATCH /api/knowledge/questions/{id}/pin`（置顶开关），无需每次通过 MCP 就能在网页/平板端随手标记重点；
     - 新增标签列表与按标签筛选接口。

4. **前端通用知识库视图升级**
   - **首页（`HomeView.vue`）**：新增「星标收藏」快捷区块（有收藏时展示）和「热门标签」云，与「知识领域」「最近更新」共同构成个人知识工作台。
   - **专题页（`TopicDetailView.vue`）**：展示条目类型微徽章（笔记 / 问答 / 指南 / 速查）、摘要与标签，置顶条目排在最前。
   - **条目详情页（`QuestionDetailView.vue`）**：
     - 顶栏支持一键「收藏（星标）」与「复制 Markdown / 链接」；展示来源链接与标签；
     - `entryType === 'qa'` 时显示「隐藏/显示解析」自测切换按钮；其他类型默认直接展示完整知识正文；
     - 新增**长文目录大纲（TOC）**（解析 Markdown/正文标题，桌面端右侧吸顶展示，移动端可折叠），显著提升长篇通用笔记的阅读效率。
   - **搜索页（`SearchView.vue`）**：在现有类型筛选基础上，支持按 `entryType` 与 `tag` 组合过滤。

### 4.3 Phase 3：个人知识库进阶体验（按需规划）
- **Web 端轻量编辑模式**：支持在详情页直接编辑标题、摘要、标签、类型与 Markdown 正文（需通过已有 API Key 鉴权），方便日常随手修改错字或补充笔记。
- **路由语义化别名**：支持 `/entries/:id` 作为主路由，保留 `/questions/:id` 重定向至 `/entries/:id`，彻底统一对外 URL 观感。
- **与平板手写笔模式联动**：将手写笔批注与条目 ID 绑定，形成个人知识库的“阅读 + 批注”闭环。

---

## 5. 推荐实施节奏与验收清单

### 实施顺序
1. **Phase 1（最快见效，低风险）**：完成全端文案/品牌去面试化 + `knowledge-organize.md` 重写 + Android 资源与前端打包同步。此时项目观感与 AI 整理行为即可彻底脱离“面试题库”标签。
2. **Phase 2（能力质变）**：落地 Flyway `V5` / `V6` 迁移、后端实体/MyBatis/REST/MCP 扩展，以及前端首页星标/标签、条目类型展示、收藏置顶交互与详情页 TOC。
3. **Phase 3（长期演进）**：按实际使用频率推进 Web 在线编辑与路由别名。

### 验收清单
- [ ] **去面试化核查**：全局检索 `frontend/src` 与 `Android/app/src/main` 中面向用户的界面文案，不再出现「面试」「题库」「刷题」「参考答案」等强面试绑定字样（技术标识符与兼容路径除外）。
- [ ] **AI 整理验证**：通过 MCP 读取 `knowledge-organize.md` 并分别整理一篇「非问答类技术笔记」与一道「自测问答」，均能合理归类并按对应类型/格式写入。
- [ ] **数据与接口兼容性**：已有数据库执行 Flyway 迁移无报错，历史分类/主题/条目内容完整保留；原有 MCP 工具调用不传新可选参数时行为完全兼容。
- [ ] **多端构建验证**：`backend` Maven 测试与构建通过、`frontend` `npm run build` 通过、`Android` Gradle 打包通过且 `applicationId` 未变更（可覆盖安装）。
- [ ] **核心体验验证**：非问答条目默认直接展开阅读无“参考答案”违和感；问答条目仍可使用遮罩自测；收藏、标签筛选、搜索过滤与长文 TOC 在桌面端和移动端均工作正常。