<script setup lang="ts">
import {
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Copy,
  ExternalLink,
  Home,
  Link2,
  Pin,
  Star,
  Tag,
} from '@lucide/vue'
import { computed, nextTick, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue'
import {
  ENTRY_TYPE_META,
  type EntryType,
  type KnowledgeCategory,
  type KnowledgeQuestion,
  type KnowledgeTopic,
} from '../api/knowledge'
import { parseQuestionPrompt } from '../utils/questionPrompt'
import { isHtmlAnswer } from '../utils/answerFormat'
import HtmlAnswerRenderer from './HtmlAnswerRenderer.vue'
import { clearEntryStemHeight, setEntryStemHeight } from '../utils/entryStem'

const props = defineProps<{
  question: KnowledgeQuestion
  category: KnowledgeCategory | null
  topic: KnowledgeTopic | null
  entryType: EntryType
  starring: boolean
  pinning: boolean
  copiedKind: 'link' | 'content' | ''
  hasAnswer: boolean
}>()

const emit = defineEmits<{
  (e: 'toggle-star'): void
  (e: 'toggle-pin'): void
  (e: 'copy-link'): void
  (e: 'copy-content'): void
}>()

const promptIsHtml = computed(() => isHtmlAnswer(props.question.questionText))
const summaryIsHtml = computed(() => isHtmlAnswer(props.question.summary ?? ''))
const parsed = computed(() => parseQuestionPrompt(promptIsHtml.value ? '' : props.question.questionText))
const isLongMode = computed(() => promptIsHtml.value || parsed.value.mode === 'long')

/** 按名称哈希取色，同名标签颜色一致。 */
const TAG_TONE_COUNT = 6
function tagTone(name: string): string {
  let hash = 0
  for (const ch of name) hash = (hash * 31 + (ch.codePointAt(0) ?? 0)) >>> 0
  return `tone-${hash % TAG_TONE_COUNT}`
}

const mobileBackTo = computed(() => {
  if (props.topic) return `/topics/${props.topic.id}`
  if (props.category) return `/categories/${props.category.id}`
  return '/'
})

const mobileBackLabel = computed(() => {
  if (props.topic?.title) return `返回 ${props.topic.title}`
  if (props.category?.name) return `返回 ${props.category.name}`
  return '返回首页'
})

const innerRef = ref<HTMLElement | null>(null)
const isExpanded = ref(true)
const needsCollapse = isLongMode
const measuredHeight = ref(0)
let resizeObserver: ResizeObserver | null = null

const viewportStyle = computed(() => {
  if (!needsCollapse.value) return undefined
  if (isExpanded.value) {
    return measuredHeight.value > 0 ? { maxHeight: `${measuredHeight.value + 8}px` } : undefined
  }
  return { maxHeight: '0px' }
})

const shortTitleRef = ref<HTMLElement | null>(null)
const shortCollapsible = ref(false)

/** 短标题同样默认提供收起/展开，不再区分长短题干。 */
function measureShortTitle() {
  shortCollapsible.value = !isLongMode.value && !!shortTitleRef.value
}

function measurePromptHeight() {
  measureShortTitle()
  if (!isLongMode.value || !innerRef.value) {
    measuredHeight.value = 0
    return
  }
  const height = Math.ceil(innerRef.value.scrollHeight)
  measuredHeight.value = height
}

function bindResizeObserver() {
  resizeObserver?.disconnect()
  resizeObserver = null
  if (typeof ResizeObserver === 'undefined' || !innerRef.value) return
  resizeObserver = new ResizeObserver(() => {
    measurePromptHeight()
  })
  resizeObserver.observe(innerRef.value)
}

const stemRef = ref<HTMLElement | null>(null)
let stemObserver: ResizeObserver | null = null

/** 把固定题干的实际高度同步到全局变量，供目录栏与锚点跳转避让。 */
function publishStemHeight() {
  setEntryStemHeight(stemRef.value?.getBoundingClientRect().height ?? 0)
}

function bindStemObserver() {
  stemObserver?.disconnect()
  stemObserver = null
  publishStemHeight()
  if (typeof ResizeObserver === 'undefined' || !stemRef.value) return
  stemObserver = new ResizeObserver(publishStemHeight)
  stemObserver.observe(stemRef.value)
}

function releaseStem() {
  stemObserver?.disconnect()
  stemObserver = null
  clearEntryStemHeight()
}
watch(
  [() => props.question.id, () => props.question.questionText],
  async () => {
    isExpanded.value = true
    measuredHeight.value = 0
    await nextTick()
    bindResizeObserver()
    measurePromptHeight()
  },
  { immediate: true },
)

onMounted(() => {
  bindResizeObserver()
  measurePromptHeight()
  window.addEventListener('resize', measurePromptHeight, { passive: true })
  void nextTick().then(bindStemObserver)
})

onActivated(() => {
  isExpanded.value = true
  void nextTick().then(() => {
    bindResizeObserver()
    bindStemObserver()
    measurePromptHeight()
  })
})

onDeactivated(releaseStem)

onUnmounted(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', measurePromptHeight)
  releaseStem()
})
</script>

<template>
  <div class="entry-header-shell">
    <!-- 桌面端单行紧凑面包屑（省略末尾“条目详情”） -->
    <nav class="desktop-breadcrumbs" aria-label="面包屑导航">
      <RouterLink to="/"><Home :size="14" aria-hidden="true" />首页</RouterLink>
      <template v-if="category">
        <ChevronRight :size="14" aria-hidden="true" />
        <RouterLink :to="`/categories/${category.id}`">{{ category.name }}</RouterLink>
      </template>
      <template v-if="topic">
        <ChevronRight :size="14" aria-hidden="true" />
        <RouterLink :to="`/topics/${topic.id}`" class="crumb-topic">{{ topic.title }}</RouterLink>
      </template>
    </nav>

    <!-- 移动端单行返回条 + #ID + 轻量图标操作 -->
    <div class="mobile-top-bar">
      <RouterLink class="mobile-back-link" :to="mobileBackTo" :title="mobileBackLabel">
        <ChevronLeft :size="17" aria-hidden="true" />
        <span>{{ mobileBackLabel }}</span>
      </RouterLink>
      <div class="mobile-top-right">
        <span class="entry-id-pill">#{{ question.id }}</span>
        <div class="icon-action-group">
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-active-star': question.starred }"
            :disabled="starring"
            :aria-pressed="Boolean(question.starred)"
            :aria-label="question.starred ? '取消收藏' : '收藏'"
            :title="question.starred ? '已收藏' : '收藏'"
            @click="emit('toggle-star')"
          >
            <Star :size="16" :fill="question.starred ? 'currentColor' : 'none'" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-active-pin': question.pinned }"
            :disabled="pinning"
            :aria-pressed="Boolean(question.pinned)"
            :aria-label="question.pinned ? '取消置顶' : '置顶'"
            :title="question.pinned ? '已置顶' : '置顶'"
            @click="emit('toggle-pin')"
          >
            <Pin :size="16" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-copied': copiedKind === 'link' }"
            :aria-label="copiedKind === 'link' ? '已复制链接' : '复制链接'"
            :title="copiedKind === 'link' ? '已复制链接' : '复制链接'"
            @click="emit('copy-link')"
          >
            <Check v-if="copiedKind === 'link'" :size="16" aria-hidden="true" />
            <Link2 v-else :size="16" aria-hidden="true" />
          </button>
          <button
            v-if="hasAnswer"
            type="button"
            class="icon-action-btn"
            :class="{ 'is-copied': copiedKind === 'content' }"
            :aria-label="copiedKind === 'content' ? '已复制正文' : '复制正文'"
            :title="copiedKind === 'content' ? '已复制正文' : '复制正文'"
            @click="emit('copy-content')"
          >
            <Check v-if="copiedKind === 'content'" :size="16" aria-hidden="true" />
            <Copy v-else :size="16" aria-hidden="true" />
          </button>
        </div>
      </div>
    </div>

    <!-- 干净文档流页眉 -->
    <header class="entry-doc-header">
      <div class="entry-meta-bar">
        <div class="entry-badges-left">
          <span :class="['entry-type-badge', `type-${entryType}`]">{{ ENTRY_TYPE_META[entryType].label }}</span>
          <span class="entry-id-pill desktop-only-id">#{{ question.id }}</span>
          <span v-if="question.pinned" class="entry-flag flag-pin"><Pin :size="11" aria-hidden="true" />专题置顶</span>
        </div>

        <!-- 桌面端轻量图标操作栏 -->
        <div class="icon-action-group desktop-only-actions">
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-active-star': question.starred }"
            :disabled="starring"
            :aria-pressed="Boolean(question.starred)"
            :aria-label="question.starred ? '取消收藏' : '收藏'"
            :title="question.starred ? '已收藏' : '收藏'"
            @click="emit('toggle-star')"
          >
            <Star :size="16" :fill="question.starred ? 'currentColor' : 'none'" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-active-pin': question.pinned }"
            :disabled="pinning"
            :aria-pressed="Boolean(question.pinned)"
            :aria-label="question.pinned ? '取消置顶' : '置顶'"
            :title="question.pinned ? '已置顶' : '置顶'"
            @click="emit('toggle-pin')"
          >
            <Pin :size="16" aria-hidden="true" />
          </button>
          <button
            type="button"
            class="icon-action-btn"
            :class="{ 'is-copied': copiedKind === 'link' }"
            :aria-label="copiedKind === 'link' ? '已复制链接' : '复制链接'"
            :title="copiedKind === 'link' ? '已复制链接' : '复制链接'"
            @click="emit('copy-link')"
          >
            <Check v-if="copiedKind === 'link'" :size="16" aria-hidden="true" />
            <Link2 v-else :size="16" aria-hidden="true" />
          </button>
          <button
            v-if="hasAnswer"
            type="button"
            class="icon-action-btn"
            :class="{ 'is-copied': copiedKind === 'content' }"
            :aria-label="copiedKind === 'content' ? '已复制正文' : '复制正文'"
            :title="copiedKind === 'content' ? '已复制正文' : '复制正文'"
            @click="emit('copy-content')"
          >
            <Check v-if="copiedKind === 'content'" :size="16" aria-hidden="true" />
            <Copy v-else :size="16" aria-hidden="true" />
          </button>
        </div>
      </div>

      <!-- 题干固定区：滚动正文时吸附在顶部栏下方 -->
      <div ref="stemRef" class="entry-stem-sticky">
        <!-- 模式 A：短标题 -->
        <div v-if="!isLongMode" class="entry-short-wrap" :class="{ 'is-collapsed': shortCollapsible && !isExpanded }">
          <h1 v-show="!shortCollapsible || isExpanded" ref="shortTitleRef" class="entry-short-title">
          <template v-for="(seg, idx) in parsed.blocks[0]?.kind === 'paragraph' ? parsed.blocks[0].segments : []" :key="idx">
            <code v-if="seg.kind === 'code'" class="prompt-code">{{ seg.text }}</code>
            <strong v-else-if="seg.kind === 'strong'" class="prompt-strong">{{ seg.text }}</strong>
            <template v-else>{{ seg.text }}</template>
          </template>
        </h1>
          <button v-if="shortCollapsible" type="button" class="short-title-toggle" :aria-expanded="isExpanded" @click="isExpanded = !isExpanded">
            <template v-if="isExpanded">收起题干 <ChevronUp :size="13" aria-hidden="true" /></template>
            <template v-else>展开题干 <ChevronDown :size="13" aria-hidden="true" /></template>
          </button>
        </div>

        <!-- 模式 B：长场景 / 结构化题干 Callout -->
        <div
          v-else
          class="entry-prompt-callout"
          :class="[`accent-${entryType}`, { 'is-collapsible': needsCollapse, 'is-expanded': isExpanded }]"
        >
          <div class="prompt-body-viewport" :style="viewportStyle" :aria-hidden="needsCollapse && !isExpanded" :inert="needsCollapse && !isExpanded">
            <div ref="innerRef" class="prompt-body-inner">
              <HtmlAnswerRenderer v-if="promptIsHtml" :source="question.questionText" frame-title="交互式题干" :enable-toc="false" />
              <template v-else>
              <h1 v-if="parsed.leadTitle" class="prompt-lead-title">
                <template v-for="(seg, idx) in parsed.leadTitle" :key="idx">
                  <code v-if="seg.kind === 'code'" class="prompt-code">{{ seg.text }}</code>
                  <strong v-else-if="seg.kind === 'strong'" class="prompt-strong">{{ seg.text }}</strong>
                  <template v-else>{{ seg.text }}</template>
                </template>
              </h1>

              <template v-for="(block, bIdx) in parsed.blocks" :key="bIdx">
                <p v-if="block.kind === 'paragraph'" class="prompt-paragraph">
                  <template v-for="(seg, sIdx) in block.segments" :key="sIdx">
                    <code v-if="seg.kind === 'code'" class="prompt-code">{{ seg.text }}</code>
                    <strong v-else-if="seg.kind === 'strong'" class="prompt-strong">{{ seg.text }}</strong>
                    <template v-else>{{ seg.text }}</template>
                  </template>
                </p>

                <ol v-else-if="block.kind === 'ordered-list'" class="prompt-ordered-list">
                  <li v-for="(item, iIdx) in block.items" :key="iIdx">
                    <span class="prompt-num-badge" aria-hidden="true">{{ item.marker }}</span>
                    <span class="prompt-item-text">
                      <template v-for="(seg, sIdx) in item.segments" :key="sIdx">
                        <code v-if="seg.kind === 'code'" class="prompt-code">{{ seg.text }}</code>
                        <strong v-else-if="seg.kind === 'strong'" class="prompt-strong">{{ seg.text }}</strong>
                        <template v-else>{{ seg.text }}</template>
                      </template>
                    </span>
                  </li>
                </ol>

                <ul v-else-if="block.kind === 'unordered-list'" class="prompt-unordered-list">
                  <li v-for="(item, iIdx) in block.items" :key="iIdx">
                    <span class="prompt-bullet-dot" aria-hidden="true"></span>
                    <span class="prompt-item-text">
                      <template v-for="(seg, sIdx) in item.segments" :key="sIdx">
                        <code v-if="seg.kind === 'code'" class="prompt-code">{{ seg.text }}</code>
                        <strong v-else-if="seg.kind === 'strong'" class="prompt-strong">{{ seg.text }}</strong>
                        <template v-else>{{ seg.text }}</template>
                      </template>
                    </span>
                  </li>
                </ul>
              </template>
              </template>
            </div>
          </div>

          <button
            v-if="needsCollapse"
            type="button"
            class="prompt-collapse-btn"
            :aria-expanded="isExpanded"
            @click="isExpanded = !isExpanded"
          >
            <template v-if="isExpanded">
              收起题干 <ChevronUp :size="15" aria-hidden="true" />
            </template>
            <template v-else>
              展开题干 <ChevronDown :size="15" aria-hidden="true" />
            </template>
          </button>
        </div>
      </div>

      <div v-if="question.summary" class="entry-summary-note">
        <HtmlAnswerRenderer v-if="summaryIsHtml" :source="question.summary" frame-title="交互式摘要" :enable-toc="false" />
        <template v-else>{{ question.summary }}</template>
      </div>

      <div v-if="question.tags?.length || question.sourceUrl" class="entry-bottom-meta">
        <div v-if="question.tags?.length" class="entry-tag-list" role="list" aria-label="标签">
          <Tag :size="14" class="entry-tag-icon" aria-hidden="true" />
          <RouterLink
            v-for="tag in question.tags"
            :key="tag"
            role="listitem"
            class="entry-tag-pill"
            :class="tagTone(tag)"
            :to="{ name: 'search', query: { tag } }"
          ><span class="tag-hash" aria-hidden="true">#</span>{{ tag }}</RouterLink>
        </div>
        <a
          v-if="question.sourceUrl"
          class="entry-source-link"
          :href="question.sourceUrl"
          target="_blank"
          rel="noopener noreferrer"
        ><ExternalLink :size="13" aria-hidden="true" />参考来源</a>
      </div>
      <div class="entry-header-rule" aria-hidden="true"></div>
    </header>
  </div>
</template>

<style scoped>
/* 页眉容器不生成盒子，让固定题干的吸附范围覆盖整个详情页 */
.entry-header-shell,
.entry-doc-header { display: contents; }

/* 桌面端单行面包屑 */
.desktop-breadcrumbs {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 12px;
  color: #64748b;
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
}
.desktop-breadcrumbs a {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #64748b;
  text-decoration: none;
  flex-shrink: 0;
}
.desktop-breadcrumbs a:hover { color: #2563eb; }
.desktop-breadcrumbs a.crumb-topic {
  flex-shrink: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  display: inline-block;
}
.desktop-breadcrumbs > svg { flex-shrink: 0; color: #94a3b8; }

/* 移动端单行返回条 */
.mobile-top-bar { display: none; }

/* 文档流页眉 */
/* 页眉底部分隔线（页眉容器为 display: contents，分隔线由独立元素承担） */
.entry-header-rule {
  margin: 14px 0 18px;
  border-bottom: 1px solid #e2e8f0;
}

/* 题干固定：滚动正文时吸附在顶部栏下方；过长时在容器内部滚动 */
.entry-stem-sticky {
  position: sticky;
  top: var(--header-height);
  z-index: 30;
  padding: 4px 0 8px;
  background: #f8fafc;
  max-height: 55vh;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.entry-meta-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}
.entry-badges-left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.entry-type-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}
.entry-type-badge.type-note { background: #eff6ff; color: #1d4ed8; }
.entry-type-badge.type-qa { background: #f3e8ff; color: #7c3aed; }
.entry-type-badge.type-guide { background: #ecfdf5; color: #047857; }
.entry-type-badge.type-cheatsheet { background: #e0f2fe; color: #0369a1; }
.entry-id-pill {
  padding: 2px 7px;
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  font-size: 11px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  flex-shrink: 0;
}
.entry-flag {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
}
.flag-pin { background: #e0f2fe; color: #0369a1; }

/* 轻量图标按钮组（32x32 触摸热区） */
.icon-action-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}
.icon-action-btn {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #64748b;
  cursor: pointer;
  transition: background .15s ease, color .15s ease, border-color .15s ease, transform var(--motion-micro, 140ms) var(--ease-micro, cubic-bezier(0.2, 0, 0, 1));
}
.icon-action-btn:hover:not(:disabled) {
  background: #f1f5f9;
  color: #1e293b;
}
.icon-action-btn:active:not(:disabled) { transform: scale(0.92); }
.icon-action-btn:disabled { opacity: .5; cursor: not-allowed; }
.icon-action-btn.is-active-star {
  background: #fef9c3;
  border-color: #fde68a;
  color: #b45309;
}
.icon-action-btn.is-active-pin {
  background: #e0f2fe;
  border-color: #bae6fd;
  color: #0369a1;
}
.icon-action-btn.is-copied {
  background: #ecfdf5;
  border-color: #a7f3d0;
  color: #047857;
}

/* 模式 A：短标题 */
.entry-short-title {
  margin: 0;
  font-size: 24px;
  line-height: 1.4;
  font-weight: 700;
  color: #0f172a;
  letter-spacing: -0.015em;
  overflow-wrap: anywhere;
}

/* 短标题收起态：题干完全隐藏，只保留切换按钮 */
.entry-short-wrap.is-collapsed .short-title-toggle {
  margin-top: 0;
}
.short-title-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  margin-top: 6px;
  padding: 3px 10px;
  border: 0;
  border-radius: 999px;
  background: #eef2f7;
  color: #475569;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: background .15s ease, color .15s ease;
}
.short-title-toggle:hover {
  background: #e2e8f0;
  color: #1d4ed8;
}

/* 模式 B：长场景 / 结构化题干 Callout */
.entry-prompt-callout {
  --prompt-accent: #3b82f6;
  position: relative;
  border: 1px solid #e2e8f0;
  border-left: 3px solid var(--prompt-accent);
  border-radius: 12px;
  background: #f8fafc;
  overflow: hidden;
}
.entry-prompt-callout.accent-note { --prompt-accent: #3b82f6; }
.entry-prompt-callout.accent-qa { --prompt-accent: #7c3aed; }
.entry-prompt-callout.accent-guide { --prompt-accent: #10b981; }
.entry-prompt-callout.accent-cheatsheet { --prompt-accent: #0284c7; }

.prompt-body-viewport {
  position: relative;
  overflow: hidden;
  transition: max-height 240ms var(--ease-enter, cubic-bezier(0.22, 1, 0.36, 1));
}
.prompt-body-inner {
  padding: 16px 20px;
  font-size: 15.5px;
  font-weight: 400;
  line-height: 1.75;
  color: #1e293b;
  overflow-wrap: anywhere;
}
.prompt-lead-title {
  margin: 0 0 10px;
  font-size: 17.5px;
  line-height: 1.45;
  font-weight: 650;
  color: #0f172a;
}
.prompt-paragraph {
  margin: 0;
}
.prompt-paragraph + .prompt-paragraph,
.prompt-paragraph + .prompt-ordered-list,
.prompt-paragraph + .prompt-unordered-list,
.prompt-ordered-list + .prompt-paragraph,
.prompt-ordered-list + .prompt-ordered-list,
.prompt-ordered-list + .prompt-unordered-list,
.prompt-unordered-list + .prompt-paragraph,
.prompt-unordered-list + .prompt-ordered-list,
.prompt-unordered-list + .prompt-unordered-list {
  margin-top: 10px;
}
.prompt-ordered-list,
.prompt-unordered-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.prompt-ordered-list li,
.prompt-unordered-list li {
  display: flex;
  align-items: flex-start;
  gap: 9px;
}
.prompt-num-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 20px;
  min-width: 20px;
  height: 20px;
  margin-top: 3px;
  padding: 0 4px;
  border-radius: 6px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  line-height: 1;
}
.accent-qa .prompt-num-badge { background: #f3e8ff; color: #7c3aed; }
.accent-guide .prompt-num-badge { background: #ecfdf5; color: #047857; }
.accent-cheatsheet .prompt-num-badge { background: #e0f2fe; color: #0369a1; }
.prompt-bullet-dot {
  flex: 0 0 6px;
  width: 6px;
  height: 6px;
  margin-top: 10px;
  border-radius: 50%;
  background: var(--prompt-accent);
  opacity: 0.72;
}
.prompt-item-text {
  flex: 1;
  min-width: 0;
}
.prompt-strong {
  font-weight: 650;
  color: #0f172a;
}
.prompt-code {
  padding: 1px 5px;
  border-radius: 5px;
  background: #e2e8f0;
  color: #0f172a;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 0.88em;
}
.prompt-collapse-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  width: 100%;
  height: 36px;
  padding: 0 12px;
  border: 0;
  border-top: 1px solid #e2e8f0;
  background: #f8fafc;
  color: #475569;
  font: inherit;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background .15s ease, color .15s ease;
}
.prompt-collapse-btn:hover {
  background: #f1f5f9;
  color: #1d4ed8;
}
/* 完全折叠时正文区高度为 0，只剩一条展开栏，去掉多余分隔线 */
.entry-prompt-callout.is-collapsible:not(.is-expanded) .prompt-collapse-btn {
  border-top: 0;
}

/* 摘要与底部标签/来源 */
.entry-summary-note {
  margin: 10px 0 0;
  padding: 8px 12px;
  border-radius: 8px;
  background: #f8fafc;
  color: #475569;
  font-size: 13.5px;
  line-height: 1.6;
}
.entry-bottom-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
}
/* 标签行：按名称着色的胶囊 */
.entry-tag-list {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.entry-tag-icon { flex-shrink: 0; color: #94a3b8; }
.entry-tag-pill {
  --tag-bg: #eff6ff;
  --tag-fg: #1d4ed8;
  --tag-bd: #dbeafe;
  display: inline-flex;
  align-items: center;
  max-width: 100%;
  padding: 3px 11px;
  border: 1px solid var(--tag-bd);
  border-radius: 999px;
  background: var(--tag-bg);
  color: var(--tag-fg);
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.5;
  text-decoration: none;
  overflow-wrap: anywhere;
  transition: transform .15s ease, box-shadow .15s ease, border-color .15s ease;
}
.entry-tag-pill .tag-hash { margin-right: 1px; opacity: .55; }
.entry-tag-pill.tone-1 { --tag-bg: #ecfdf5; --tag-fg: #047857; --tag-bd: #d1fae5; }
.entry-tag-pill.tone-2 { --tag-bg: #fffbeb; --tag-fg: #b45309; --tag-bd: #fde68a; }
.entry-tag-pill.tone-3 { --tag-bg: #f5f3ff; --tag-fg: #6d28d9; --tag-bd: #ddd6fe; }
.entry-tag-pill.tone-4 { --tag-bg: #fff1f2; --tag-fg: #be123c; --tag-bd: #fecdd3; }
.entry-tag-pill.tone-5 { --tag-bg: #ecfeff; --tag-fg: #0e7490; --tag-bd: #a5f3fc; }
.entry-tag-pill:hover {
  transform: translateY(-1px);
  border-color: var(--tag-fg);
  box-shadow: 0 2px 6px rgba(15, 23, 42, .08);
  text-decoration: none;
}
.entry-source-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
  color: #2563eb;
  text-decoration: none;
}
.entry-source-link:hover { text-decoration: underline; }

@media (max-width: 640px) {
  .entry-stem-sticky { max-height: 45vh; }
  .entry-header-rule { margin: 12px 0 14px; }
  .desktop-breadcrumbs,
  .desktop-only-id,
  .desktop-only-actions {
    display: none;
  }
  .mobile-top-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    margin-bottom: 8px;
    min-height: 32px;
  }
  .mobile-back-link {
    display: inline-flex;
    align-items: center;
    gap: 2px;
    min-width: 0;
    flex: 1;
    color: #475569;
    font-size: 13px;
    font-weight: 600;
    text-decoration: none;
  }
  .mobile-back-link svg { flex-shrink: 0; color: #64748b; }
  .mobile-back-link span {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .mobile-top-right {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
  .entry-meta-bar { margin-bottom: 8px; }
  .entry-short-title {
    font-size: 20px;
    line-height: 1.42;
  }
  .prompt-body-inner {
    padding: 14px 14px;
    font-size: 15px;
  }
  .prompt-lead-title {
    font-size: 16.5px;
    margin-bottom: 8px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .prompt-body-viewport,
  .icon-action-btn,
  .entry-tag-pill,
  .prompt-collapse-btn {
    transition: none;
  }
  .icon-action-btn:active:not(:disabled) { transform: none; }
}
</style>