<script setup lang="ts">
import {
  Home,
  ChevronRight,
  ChevronDown,
  BookOpenText,
  BookOpenCheck,
  Eye,
  EyeOff,
  ArrowLeft,
  ArrowRight,
  ArrowUp,
  ArrowUpRight,
  CircleHelp,
  AlertCircle,
  Shuffle,
  Star,
  Pin,
  Link2,
  Copy,
  Check,
  ExternalLink,
  ListTree,
} from '@lucide/vue'
import axios from 'axios'
import { computed, nextTick, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue'
import { useCachedRoute } from '../router/useCachedRoute'
import {
  ENTRY_TYPE_META,
  getCategory,
  getQuestion,
  getQuestionNeighbors,
  getTopic,
  normalizeEntryType,
  toggleQuestionPin,
  toggleQuestionStar,
  type KnowledgeCategory,
  type KnowledgeQuestion,
  type KnowledgeTopic,
  type QuestionNeighbors,
} from '../api/knowledge'
import MarkdownContent from '../components/MarkdownContent.vue'
import HtmlAnswerRenderer, { type TocHeading } from '../components/HtmlAnswerRenderer.vue'
import { isHtmlAnswer } from '../utils/answerFormat'
import { useRandomQuestion } from '../composables/useRandomQuestion'

/** 条目详情通过主键获取完整正文与元数据，支持星标、置顶、复制、自测遮罩与长文目录大纲（TOC）。 */
const route = useCachedRoute()
const question = ref<KnowledgeQuestion | null>(null)
const topic = ref<KnowledgeTopic | null>(null)
const category = ref<KnowledgeCategory | null>(null)
const neighbors = ref<QuestionNeighbors>({ previous: null, next: null })
const loading = ref(true)
const errorMessage = ref('')
const notFound = ref(false)
const showAnswer = ref(true)
const readProgress = ref(0)
const showBackToTop = ref(false)
const isActiveView = ref(true)
const starring = ref(false)
const pinning = ref(false)
const copiedKind = ref<'link' | 'content' | ''>('')
const tocHeadings = ref<TocHeading[]>([])
const mobileTocOpen = ref(false)
const markdownContainerRef = ref<HTMLElement | null>(null)
const htmlRendererRef = ref<InstanceType<typeof HtmlAnswerRenderer> | null>(null)
let scrollRafId = 0
let copyTimer: number | null = null

const { loading: randomLoading, errorMessage: randomError, goRandom } = useRandomQuestion()
let requestVersion = 0

const previousQuestion = computed(() => neighbors.value.previous)
const nextQuestion = computed(() => neighbors.value.next)
const answerText = computed(() => question.value?.answerText?.trim() || '')
const answerIsHtml = computed(() => isHtmlAnswer(answerText.value))
const entryType = computed(() => normalizeEntryType(question.value?.entryType))
const isQaEntry = computed(() => entryType.value === 'qa')
const hasToc = computed(() => showAnswer.value && tocHeadings.value.length >= 2)

function syncReadingMetrics() {
  scrollRafId = 0
  if (!isActiveView.value) return
  const doc = document.documentElement
  const maxScroll = Math.max(0, doc.scrollHeight - window.innerHeight)
  const y = window.scrollY
  readProgress.value = maxScroll > 40 ? Math.min(1, Math.max(0, y / maxScroll)) : 0
  showBackToTop.value = y > 360
}

function scheduleReadingMetrics() {
  if (scrollRafId || !isActiveView.value) return
  scrollRafId = window.requestAnimationFrame(syncReadingMetrics)
}

function scrollToTop() {
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  window.scrollTo({ top: 0, behavior: reduceMotion ? 'auto' : 'smooth' })
}

function parseQuestionId(value: unknown): number | null {
  if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value)) return null
  const id = Number(value)
  return Number.isSafeInteger(id) ? id : null
}

function extractMarkdownHeadings() {
  if (answerIsHtml.value || !markdownContainerRef.value) return
  const nodes = markdownContainerRef.value.querySelectorAll('h1, h2, h3')
  const list: TocHeading[] = []
  nodes.forEach((node, idx) => {
    const text = (node.textContent || '').replace(/\s+/g, ' ').trim()
    if (!text) return
    const id = `md-toc-h-${idx + 1}`
    node.setAttribute('id', id)
    list.push({ id, text, level: Number(node.tagName.slice(1)) || 2 })
  })
  tocHeadings.value = list
}

function onHtmlHeadings(items: TocHeading[]) {
  if (answerIsHtml.value) {
    tocHeadings.value = items
  }
}

function jumpToHeading(id: string) {
  mobileTocOpen.value = false
  if (answerIsHtml.value) {
    htmlRendererRef.value?.scrollToHeading(id)
    return
  }
  const target = markdownContainerRef.value?.querySelector(`#${CSS.escape(id)}`)
  if (target) {
    const top = target.getBoundingClientRect().top + window.scrollY - 84
    const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    window.scrollTo({ top: Math.max(0, top), behavior: reduceMotion ? 'auto' : 'smooth' })
  }
}

async function copyText(text: string, kind: 'link' | 'content') {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.style.position = 'fixed'
      ta.style.opacity = '0'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
    }
    copiedKind.value = kind
    if (copyTimer) window.clearTimeout(copyTimer)
    copyTimer = window.setTimeout(() => {
      copiedKind.value = ''
    }, 1800)
  } catch (err) {
    console.error('复制失败', err)
  }
}

function copyEntryLink() {
  void copyText(window.location.href, 'link')
}

function copyEntryContent() {
  if (!question.value) return
  const text = `# ${question.value.questionText}

${answerText.value}`
  void copyText(text, 'content')
}

async function handleToggleStar() {
  if (!question.value || starring.value) return
  starring.value = true
  try {
    question.value = await toggleQuestionStar(question.value.id)
  } catch (err) {
    console.error('星标状态更新失败', err)
  } finally {
    starring.value = false
  }
}

async function handleTogglePin() {
  if (!question.value || pinning.value) return
  pinning.value = true
  try {
    question.value = await toggleQuestionPin(question.value.id)
  } catch (err) {
    console.error('置顶状态更新失败', err)
  } finally {
    pinning.value = false
  }
}

async function loadQuestion() {
  const version = ++requestVersion
  question.value = null
  topic.value = null
  category.value = null
  neighbors.value = { previous: null, next: null }
  tocHeadings.value = []
  mobileTocOpen.value = false
  loading.value = true
  errorMessage.value = ''
  notFound.value = false
  showAnswer.value = true

  const questionId = parseQuestionId(route.params.id)
  if (questionId === null) {
    notFound.value = true
    loading.value = false
    return
  }

  try {
    const current = await getQuestion(questionId)
    if (version !== requestVersion) return
    const [currentTopic, adjacent] = await Promise.all([
      getTopic(current.topicId),
      getQuestionNeighbors(questionId),
    ])
    if (version !== requestVersion) return
    const currentCategory = await getCategory(currentTopic.categoryId)
    if (version !== requestVersion) return
    question.value = current
    topic.value = currentTopic
    category.value = currentCategory
    neighbors.value = adjacent
  } catch (error) {
    if (version !== requestVersion) return
    if (axios.isAxiosError(error) && error.response?.status === 404) notFound.value = true
    else {
      errorMessage.value = '条目数据加载失败，请检查网络连接后重试。'
      console.error('条目详情加载失败', error)
    }
  } finally {
    if (version === requestVersion) {
      loading.value = false
      await nextTick()
      extractMarkdownHeadings()
      syncReadingMetrics()
    }
  }
}

watch(() => route.params.id, () => { void loadQuestion() }, { immediate: true })
watch(answerText, async () => {
  await nextTick()
  extractMarkdownHeadings()
})

onMounted(() => {
  window.addEventListener('scroll', scheduleReadingMetrics, { passive: true })
  window.addEventListener('resize', scheduleReadingMetrics, { passive: true })
})
onActivated(() => {
  isActiveView.value = true
  scheduleReadingMetrics()
})
onDeactivated(() => {
  isActiveView.value = false
  if (scrollRafId) { window.cancelAnimationFrame(scrollRafId); scrollRafId = 0 }
})
onUnmounted(() => {
  window.removeEventListener('scroll', scheduleReadingMetrics)
  window.removeEventListener('resize', scheduleReadingMetrics)
  if (scrollRafId) { window.cancelAnimationFrame(scrollRafId); scrollRafId = 0 }
  if (copyTimer) window.clearTimeout(copyTimer)
})
</script>

<template>
  <div class="question-page">
    <div v-if="isActiveView && question && !loading" class="reading-progress-track" aria-hidden="true">
      <div class="reading-progress-bar" :style="{ transform: `scaleX(${readProgress})` }"></div>
    </div>

    <nav class="breadcrumbs" aria-label="面包屑导航">
      <RouterLink to="/"><Home :size="15" aria-hidden="true" />首页</RouterLink>
      <template v-if="category">
        <ChevronRight :size="15" aria-hidden="true" />
        <RouterLink :to="`/categories/${category.id}`">{{ category.name }}</RouterLink>
      </template>
      <template v-if="topic">
        <ChevronRight :size="15" aria-hidden="true" />
        <RouterLink :to="`/topics/${topic.id}`">{{ topic.title }}</RouterLink>
      </template>
      <ChevronRight :size="15" aria-hidden="true" />
      <span aria-current="page">条目详情</span>
    </nav>

    <div v-if="loading" class="skeleton-page" role="status" aria-label="加载条目详情中">
      <div class="skeleton-card skeleton-hero" aria-hidden="true">
        <div class="skeleton-line skeleton-line-xl skeleton-shimmer" style="width: 72%"></div>
        <div class="skeleton-line skeleton-shimmer" style="width: 44%"></div>
      </div>
      <div class="skeleton-card skeleton-answer" aria-hidden="true">
        <div class="skeleton-line skeleton-line-lg skeleton-shimmer" style="width: 30%"></div>
        <div class="skeleton-line skeleton-shimmer" style="width: 96%"></div>
        <div class="skeleton-line skeleton-shimmer" style="width: 88%"></div>
        <div class="skeleton-line skeleton-shimmer" style="width: 78%"></div>
      </div>
    </div>

    <section v-else-if="notFound" class="state-card">
      <div class="state-icon" aria-hidden="true"><CircleHelp :size="34" /></div>
      <h1>未找到对应条目</h1>
      <p>该知识条目可能已被移除，或链接地址不正确。</p>
      <RouterLink class="primary-link" to="/">返回首页</RouterLink>
    </section>

    <section v-else-if="errorMessage" class="state-card" role="alert">
      <div class="state-icon is-error" aria-hidden="true"><AlertCircle :size="34" /></div>
      <h1>加载失败</h1>
      <p>{{ errorMessage }}</p>
      <button type="button" class="primary-link" @click="loadQuestion">重新加载</button>
    </section>

    <template v-else-if="question">
      <header class="question-hero">
        <div class="entry-badges-row">
          <span :class="['entry-type-badge', `type-${entryType}`]">{{ ENTRY_TYPE_META[entryType].label }}</span>
          <span class="entry-id-pill">#{{ question.id }}</span>
          <span v-if="question.pinned" class="entry-flag flag-pin"><Pin :size="11" aria-hidden="true" />专题置顶</span>
          <span v-if="question.starred" class="entry-flag flag-star"><Star :size="11" aria-hidden="true" />已星标</span>
        </div>
        <div class="hero-title-row">
          <span class="hero-icon" aria-hidden="true"><BookOpenText :size="20" /></span>
          <h1>{{ question.questionText }}</h1>
        </div>
        <p v-if="question.summary" class="entry-summary-banner">{{ question.summary }}</p>
        <div v-if="question.tags?.length || question.sourceUrl" class="entry-meta-strip">
          <div v-if="question.tags?.length" class="entry-tag-list">
            <RouterLink
              v-for="tag in question.tags"
              :key="tag"
              class="entry-tag-link"
              :to="{ name: 'search', query: { tag } }"
            ># {{ tag }}</RouterLink>
          </div>
          <a
            v-if="question.sourceUrl"
            class="entry-source-link"
            :href="question.sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
          ><ExternalLink :size="13" aria-hidden="true" />参考来源</a>
        </div>
        <div class="hero-footer">
          <div class="hero-topic-links">
            <span class="topic-label">{{ topic?.title || '知识专题' }}</span>
            <RouterLink v-if="topic" class="topic-return" :to="`/topics/${topic.id}`">返回专题 <ArrowUpRight :size="15" aria-hidden="true" /></RouterLink>
          </div>
          <div class="entry-toolbar">
            <button type="button" class="tool-chip" :class="{ 'is-active-star': question.starred }" :disabled="starring" @click="handleToggleStar">
              <Star :size="15" :fill="question.starred ? 'currentColor' : 'none'" aria-hidden="true" />{{ question.starred ? '已收藏' : '收藏' }}
            </button>
            <button type="button" class="tool-chip" :class="{ 'is-active-pin': question.pinned }" :disabled="pinning" @click="handleTogglePin">
              <Pin :size="15" aria-hidden="true" />{{ question.pinned ? '已置顶' : '置顶' }}
            </button>
            <button type="button" class="tool-chip" @click="copyEntryLink">
              <Check v-if="copiedKind === 'link'" :size="15" aria-hidden="true" />
              <Link2 v-else :size="15" aria-hidden="true" />{{ copiedKind === 'link' ? '已复制链接' : '复制链接' }}
            </button>
            <button v-if="answerText" type="button" class="tool-chip" @click="copyEntryContent">
              <Check v-if="copiedKind === 'content'" :size="15" aria-hidden="true" />
              <Copy v-else :size="15" aria-hidden="true" />{{ copiedKind === 'content' ? '已复制正文' : '复制正文' }}
            </button>
          </div>
        </div>
      </header>

      <div v-if="hasToc" class="mobile-toc-panel">
        <button type="button" class="mobile-toc-toggle" :aria-expanded="mobileTocOpen" @click="mobileTocOpen = !mobileTocOpen">
          <span class="mobile-toc-title"><ListTree :size="16" aria-hidden="true" />目录大纲（{{ tocHeadings.length }}）</span>
          <ChevronDown :size="16" :class="{ 'is-rotated': mobileTocOpen }" aria-hidden="true" />
        </button>
        <ul v-if="mobileTocOpen" class="toc-list">
          <li v-for="item in tocHeadings" :key="item.id" :class="`toc-level-${item.level}`">
            <button type="button" @click="jumpToHeading(item.id)">{{ item.text }}</button>
          </li>
        </ul>
      </div>

      <div class="detail-layout" :class="{ 'has-toc': hasToc }">
        <section class="answer-section" aria-labelledby="answer-heading">
          <div class="answer-heading">
            <h2 id="answer-heading"><BookOpenCheck :size="23" aria-hidden="true" />{{ isQaEntry ? '解析内容' : '内容详情' }}</h2>
            <button v-if="answerText && isQaEntry" type="button" class="answer-toggle" @click="showAnswer = !showAnswer">
              <EyeOff v-if="showAnswer" :size="16" aria-hidden="true" />
              <Eye v-else :size="16" aria-hidden="true" />
              {{ showAnswer ? '自测遮罩' : '显示解析' }}
            </button>
          </div>
          <div class="answer-card" :class="{ 'answer-card-html': answerIsHtml && showAnswer, 'is-empty': !answerText, 'is-hidden': !showAnswer, 'is-collapsed': !showAnswer }">
            <p v-if="!answerText" class="empty-answer">该条目尚未补充正文内容。</p>
            <template v-else>
              <div class="answer-collapse" :class="{ 'is-collapsed': !showAnswer }">
                <div class="answer-collapse-inner">
                  <HtmlAnswerRenderer v-if="answerIsHtml" ref="htmlRendererRef" :source="answerText" @headings="onHtmlHeadings" />
                  <div v-else ref="markdownContainerRef">
                    <MarkdownContent class="answer-text" :source="answerText" />
                  </div>
                </div>
              </div>
              <p v-if="!showAnswer" class="hidden-answer">解析已遮罩，点击右上角“显示解析”查看</p>
            </template>
          </div>
        </section>

        <aside v-if="hasToc" class="desktop-toc" aria-label="目录大纲">
          <div class="desktop-toc-card">
            <div class="desktop-toc-header"><ListTree :size="15" aria-hidden="true" />目录大纲</div>
            <ul class="toc-list">
              <li v-for="item in tocHeadings" :key="item.id" :class="`toc-level-${item.level}`">
                <button type="button" @click="jumpToHeading(item.id)">{{ item.text }}</button>
              </li>
            </ul>
          </div>
        </aside>
      </div>

      <nav v-if="previousQuestion || nextQuestion" class="question-navigation" aria-label="条目切换">
        <RouterLink v-if="previousQuestion" class="nav-card" :to="`/entries/${previousQuestion.id}`">
          <span class="nav-direction"><ArrowLeft :size="16" aria-hidden="true" />上一篇</span>
          <strong>{{ previousQuestion.questionText }}</strong>
        </RouterLink>
        <RouterLink v-if="nextQuestion" class="nav-card nav-next" :to="`/entries/${nextQuestion.id}`">
          <span class="nav-direction">下一篇<ArrowRight :size="16" aria-hidden="true" /></span>
          <strong>{{ nextQuestion.questionText }}</strong>
        </RouterLink>
      </nav>

      <div class="random-next">
        <button type="button" class="random-next-button" :disabled="randomLoading" @click="goRandom(question.id)">
          <Shuffle :size="17" aria-hidden="true" />{{ randomLoading ? '加载中…' : '随手回顾下一篇' }}
        </button>
        <span v-if="randomError" class="random-next-error" role="alert">{{ randomError }}</span>
      </div>
    </template>

    <Transition name="fab-pop">
      <button
        v-if="isActiveView && question && !loading && showBackToTop"
        type="button"
        class="back-to-top-fab"
        aria-label="回到顶部"
        title="回到顶部"
        @click="scrollToTop"
      >
        <ArrowUp :size="19" aria-hidden="true" />
      </button>
    </Transition>
  </div>
</template>

<style scoped>
.question-page { padding: 0; color: #0f172a; }
.breadcrumbs { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: var(--breadcrumb-gap); color: #64748b; font-size: 13px; }
.breadcrumbs a { display: inline-flex; align-items: center; gap: 5px; color: #475569; text-decoration: none; }
.breadcrumbs a:hover { color: #2563eb; }
.breadcrumbs > svg { flex-shrink: 0; color: #94a3b8; }
.question-hero { padding: 18px 22px; border: 1px solid #bfdbfe; border-radius: var(--hero-radius); background: #f5f8fe; }
.hero-title-row { display: flex; align-items: flex-start; gap: 12px; margin-bottom: 12px; }
.hero-icon { display: grid; flex: 0 0 36px; width: 36px; height: 36px; place-items: center; border: 1px solid #d2e2ff; border-radius: 10px; background: #fff; color: #3767cd; box-shadow: 0 4px 12px #315ed214; }
.question-hero h1 { margin: 0; font-size: clamp(20px, 2.6vw, 26px); line-height: 1.4; white-space: pre-wrap; overflow-wrap: anywhere; }
.hero-footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; padding-top: 12px; border-top: 1px solid #dbeafe; }
.topic-label { color: #475569; font-size: 13px; }
.topic-link { display: inline-flex; align-items: center; gap: 5px; color: #1d4ed8; font-size: 13px; font-weight: 600; }
.answer-section { margin-top: 18px; }
.answer-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 10px; }
.answer-heading h2 { display: inline-flex; align-items: center; gap: 8px; margin: 0; font-size: 19px; }
.answer-heading h2 > svg { width: 19px; height: 19px; color: #4774d4; flex-shrink: 0; }
.answer-toggle { display: inline-flex; align-items: center; justify-content: center; gap: 6px; min-height: 36px; padding: 7px 12px; border: 1px solid #bfdbfe; border-radius: 9px; background: #fff; color: #1d4ed8; font: inherit; font-size: 13px; font-weight: 600; cursor: pointer; }
.answer-toggle { transition: background .16s, border-color .16s, transform var(--motion-micro, 140ms) var(--ease-micro, cubic-bezier(0.2, 0, 0, 1)); }
.answer-toggle:hover { background: #eff6ff; }
.answer-toggle:active { transform: scale(0.95); }
.reading-progress-track { position: fixed; top: var(--header-height); left: 0; right: 0; z-index: 45; height: 2px; background: transparent; pointer-events: none; }
.reading-progress-bar { width: 100%; height: 100%; background: linear-gradient(90deg, #3b82f6, #6366f1); transform-origin: left center; will-change: transform; }
.answer-collapse { display: grid; grid-template-rows: 1fr; opacity: 1; transition: grid-template-rows 240ms var(--ease-enter, cubic-bezier(0.22, 1, 0.36, 1)), opacity 200ms var(--ease-micro, cubic-bezier(0.2, 0, 0, 1)); }
.answer-collapse.is-collapsed { grid-template-rows: 0fr; opacity: 0; }
.answer-collapse-inner { overflow: hidden; min-height: 0; }
.answer-card.is-collapsed { min-height: 0; padding: 14px 18px; }
.back-to-top-fab { position: fixed; right: 16px; bottom: 22px; z-index: 35; display: grid; place-items: center; width: 42px; height: 42px; padding: 0; border: 1px solid #dbeafe; border-radius: 50%; background: rgba(255, 255, 255, .94); color: #2563eb; box-shadow: 0 8px 22px rgba(30, 64, 175, .16); backdrop-filter: blur(8px); -webkit-backdrop-filter: blur(8px); cursor: pointer; transition: background .16s, transform var(--motion-micro, 140ms) var(--ease-micro, cubic-bezier(0.2, 0, 0, 1)), box-shadow .16s; }
.back-to-top-fab:hover { background: #eff6ff; box-shadow: 0 10px 26px rgba(30, 64, 175, .22); }
.back-to-top-fab:active { transform: scale(0.92); }
.fab-pop-enter-active { transition: opacity 220ms var(--ease-enter, cubic-bezier(0.22, 1, 0.36, 1)), transform 220ms var(--ease-enter, cubic-bezier(0.22, 1, 0.36, 1)); }
.fab-pop-leave-active { transition: opacity 150ms var(--ease-exit, cubic-bezier(0.4, 0, 1, 1)), transform 150ms var(--ease-exit, cubic-bezier(0.4, 0, 1, 1)); }
.fab-pop-enter-from, .fab-pop-leave-to { opacity: 0; transform: translateY(10px) scale(0.9); }
.answer-card { min-height: 100px; padding: 20px 24px; border: 1px solid #e2e8f0; border-radius: 14px; background: #fff; box-shadow: 0 6px 20px #0f172a07; }
.answer-card.answer-card-html { min-height: 0; padding: 0; border: 0; border-radius: 0; background: transparent; box-shadow: none; overflow: visible; }
.answer-text { line-height: 1.78; }
.empty-answer, .hidden-answer { margin: 0; color: #64748b; font-size: 14px; line-height: 1.75; }
.question-navigation { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; margin-top: 20px; }
.nav-card { display: flex; flex-direction: column; gap: 6px; padding: 14px 16px; border: 1px solid #e2e8f0; border-radius: var(--card-radius); background: #fff; color: #0f172a; text-decoration: none; transition: border-color .18s, transform .18s, box-shadow .18s; }
.nav-card:hover { border-color: #93c5fd; transform: translateY(-2px); box-shadow: 0 10px 22px #1d4ed812; }
.nav-card:active { transform: scale(0.982); background: #f5f9ff; border-color: #93c5fd; transition-duration: 100ms; }
.nav-direction { display: inline-flex; align-items: center; gap: 6px; color: #2563eb; font-size: 12px; font-weight: 700; }
.nav-card strong { overflow-wrap: anywhere; line-height: 1.45; font-size: 14px; }
.nav-next { text-align: right; }
.nav-next .nav-direction { justify-content: flex-end; }
.random-next { display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 10px; margin-top: 14px; }
.random-next-button { display: inline-flex; align-items: center; gap: 7px; min-height: 38px; padding: 9px 18px; border: 1px solid #c7d7f5; border-radius: 10px; background: #fff; color: #2563eb; font: inherit; font-size: 14px; font-weight: 700; cursor: pointer; transition: border-color .18s, background .18s; }
.random-next-button { transition: border-color .18s, background .18s, transform var(--motion-micro, 140ms) var(--ease-micro, cubic-bezier(0.2, 0, 0, 1)); }
.random-next-button:hover:not(:disabled) { border-color: #93b4ee; background: #f4f8ff; }
.random-next-button:active:not(:disabled) { transform: scale(0.97); background: #eff6ff; }
.random-next-button:disabled { cursor: progress; opacity: .7; }
.random-next-error { color: #b91c1c; font-size: 13px; }
.state-panel { padding: 36px 20px; border: 1px solid #e2e8f0; border-radius: 14px; background: #fff; text-align: center; }
.state-panel h1 { margin: 0 0 8px; font-size: 19px; }
.state-panel p { margin: 0 auto 16px; color: #64748b; font-size: 14px; line-height: 1.65; }
.state-symbol { display: grid; place-items: center; width: 48px; height: 48px; margin: 0 auto 12px; border-radius: 14px; background: #eff6ff; color: #2563eb; }
.primary-action { display: inline-block; padding: 9px 18px; border: 0; border-radius: 9px; background: #2563eb; color: #fff; font: inherit; font-size: 14px; font-weight: 600; text-decoration: none; cursor: pointer; }
.loading-spinner { display: block; width: 34px; height: 34px; margin: 0 auto 14px; border: 3px solid #dbeafe; border-top-color: #2563eb; border-radius: 50%; animation: spin .9s linear infinite; }
.question-page a:focus-visible, .question-page button:focus-visible { outline: 3px solid #2563eb; outline-offset: 3px; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 720px) {
  .question-hero { padding: 14px 16px; }
  .hero-title-row { gap: 10px; }
  .hero-icon { flex-basis: 32px; height: 32px; }
  .answer-heading h2 { font-size: 18px; }
  .answer-card { padding: 16px; }
  .question-navigation { grid-template-columns: 1fr; gap: 10px; }
  .nav-next { text-align: left; }
  .nav-next .nav-direction { justify-content: flex-start; }
  .state-panel { padding: 28px 16px; }
}
@media (prefers-reduced-motion: reduce) {
  .nav-card { transition: none; }
  .nav-card:hover, .nav-card:active, .answer-toggle:active, .random-next-button:active, .back-to-top-fab:active { transform: none; }
  .answer-collapse, .fab-pop-enter-active, .fab-pop-leave-active { transition: none; }
  .loading-spinner { animation: none; }
}
.entry-badges-row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-bottom: 10px; }
.entry-type-badge { display: inline-flex; align-items: center; padding: 2px 9px; border-radius: 999px; font-size: 12px; font-weight: 700; }
.entry-type-badge.type-note { background: #eff6ff; color: #1d4ed8; }
.entry-type-badge.type-qa { background: #fef3c7; color: #b45309; }
.entry-type-badge.type-guide { background: #ecfdf5; color: #047857; }
.entry-type-badge.type-cheatsheet { background: #f3e8ff; color: #7e22ce; }
.entry-id-pill { padding: 2px 7px; border-radius: 999px; background: #e2e8f0; color: #475569; font-size: 11px; font-weight: 700; }
.entry-flag { display: inline-flex; align-items: center; gap: 3px; padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; }
.flag-pin { background: #e0f2fe; color: #0369a1; }
.flag-star { background: #fef9c3; color: #a16207; }
.entry-summary-banner { margin: 0 0 12px; padding: 10px 12px; border-radius: 10px; background: #ffffffb8; border: 1px solid #dbeafe; color: #334155; font-size: 14px; line-height: 1.6; }
.entry-meta-strip { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 12px; }
.entry-tag-list { display: flex; flex-wrap: wrap; gap: 6px; }
.entry-tag-link { display: inline-flex; align-items: center; padding: 3px 10px; border-radius: 999px; background: #fff; border: 1px solid #dbeafe; color: #1e40af; font-size: 12px; font-weight: 600; text-decoration: none; }
.entry-tag-link:hover { background: #eff6ff; border-color: #93c5fd; }
.entry-source-link { display: inline-flex; align-items: center; gap: 5px; font-size: 12px; font-weight: 600; color: #2563eb; text-decoration: none; }
.entry-source-link:hover { text-decoration: underline; }
.hero-topic-links { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.entry-toolbar { display: flex; flex-wrap: wrap; gap: 6px; }
.tool-chip { display: inline-flex; align-items: center; gap: 5px; height: 32px; padding: 0 11px; border: 1px solid #cbd5e1; border-radius: 999px; background: #fff; color: #334155; font: inherit; font-size: 12px; font-weight: 600; cursor: pointer; transition: border-color .16s ease, background .16s ease, color .16s ease; }
.tool-chip:hover:not(:disabled) { border-color: #93c5fd; background: #eff6ff; color: #1d4ed8; }
.tool-chip:disabled { opacity: .55; cursor: not-allowed; }
.tool-chip.is-active-star { border-color: #f59e0b; background: #fef9c3; color: #b45309; }
.tool-chip.is-active-pin { border-color: #38bdf8; background: #e0f2fe; color: #0369a1; }
.detail-layout { display: block; }
.detail-layout.has-toc { display: grid; grid-template-columns: minmax(0, 1fr) 236px; gap: 20px; align-items: start; }
.desktop-toc { position: sticky; top: 82px; max-height: calc(100vh - 104px); overflow-y: auto; }
.desktop-toc-card { padding: 14px; border: 1px solid #e2e8f0; border-radius: 14px; background: #fff; }
.desktop-toc-header { display: flex; align-items: center; gap: 6px; margin-bottom: 10px; font-size: 13px; font-weight: 700; color: #334155; }
.mobile-toc-panel { display: none; margin-top: 14px; border: 1px solid #e2e8f0; border-radius: 12px; background: #fff; overflow: hidden; }
.mobile-toc-toggle { display: flex; width: 100%; align-items: center; justify-content: space-between; padding: 11px 14px; border: 0; background: #f8fafc; color: #334155; font: inherit; font-size: 13px; font-weight: 700; cursor: pointer; }
.mobile-toc-title { display: inline-flex; align-items: center; gap: 6px; }
.mobile-toc-toggle svg.is-rotated { transform: rotate(180deg); }
.toc-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
.mobile-toc-panel .toc-list { padding: 10px 14px; border-top: 1px solid #e2e8f0; }
.toc-list li button { display: block; width: 100%; padding: 5px 8px; border: 0; border-radius: 7px; background: transparent; color: #475569; font: inherit; font-size: 13px; line-height: 1.45; text-align: left; cursor: pointer; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.toc-list li button:hover { background: #eff6ff; color: #1d4ed8; }
.toc-list li.toc-level-3 button { padding-left: 20px; font-size: 12px; color: #64748b; }
@media (max-width: 1080px) {
  .detail-layout.has-toc { display: block; }
  .desktop-toc { display: none; }
  .mobile-toc-panel { display: block; }
}
</style>