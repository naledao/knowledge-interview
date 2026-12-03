import { isHtmlAnswer } from './answerFormat'

export type PromptInlineSegment =
  | { kind: 'text'; text: string }
  | { kind: 'strong'; text: string }
  | { kind: 'code'; text: string }

export type PromptBlock =
  | { kind: 'paragraph'; segments: PromptInlineSegment[] }
  | { kind: 'ordered-list'; items: { marker: string; segments: PromptInlineSegment[] }[] }
  | { kind: 'unordered-list'; items: { segments: PromptInlineSegment[] }[] }

export interface ParsedQuestionPrompt {
  mode: 'short' | 'long'
  raw: string
  leadTitle: PromptInlineSegment[] | null
  blocks: PromptBlock[]
}

const SHORT_TITLE_MAX_LENGTH = 60
const LEAD_TITLE_MAX_LENGTH = 45

const ORDERED_LIST_RE = /^\s*(?:(\d+)[.)]\s+|(\d+)[、）]\s*|[（(](\d+)[)）]\s*)(.+)$/
const UNORDERED_LIST_RE = /^\s*[-•*]\s+(.+)$/
const INLINE_TOKEN_RE = /`([^`\n]+)`|\*\*([^*\n]+)\*\*/g

/** 将单行文本安全拆分为纯文本 / 粗体 / 行内代码片段，供 Vue 文本插值渲染（防 XSS）。 */
export function parseInlineSegments(text: string): PromptInlineSegment[] {
  if (!text) return []
  const segments: PromptInlineSegment[] = []
  let cursor = 0
  INLINE_TOKEN_RE.lastIndex = 0
  let match: RegExpExecArray | null
  while ((match = INLINE_TOKEN_RE.exec(text)) !== null) {
    if (match.index > cursor) {
      segments.push({ kind: 'text', text: text.slice(cursor, match.index) })
    }
    if (match[1] !== undefined) {
      segments.push({ kind: 'code', text: match[1] })
    } else if (match[2] !== undefined) {
      segments.push({ kind: 'strong', text: match[2] })
    }
    cursor = match.index + match[0].length
  }
  if (cursor < text.length) {
    segments.push({ kind: 'text', text: text.slice(cursor) })
  }
  return segments.length ? segments : [{ kind: 'text', text }]
}

function matchOrderedList(line: string): { marker: string; content: string } | null {
  const match = ORDERED_LIST_RE.exec(line)
  if (!match) return null
  const marker = match[1] ?? match[2] ?? match[3]
  const content = (match[4] ?? '').trim()
  if (!marker || !content) return null
  return { marker, content }
}

function matchUnorderedList(line: string): string | null {
  const match = UNORDERED_LIST_RE.exec(line)
  if (!match) return null
  const content = (match[1] ?? '').trim()
  return content || null
}

function isListLine(line: string): boolean {
  return matchOrderedList(line) !== null || matchUnorderedList(line) !== null
}

function parseLinesToBlocks(lines: string[]): PromptBlock[] {
  const blocks: PromptBlock[] = []
  for (const rawLine of lines) {
    const trimmed = rawLine.trim()
    if (!trimmed) continue

    const ordered = matchOrderedList(trimmed)
    if (ordered) {
      const last = blocks[blocks.length - 1]
      const item = { marker: ordered.marker, segments: parseInlineSegments(ordered.content) }
      if (last && last.kind === 'ordered-list') {
        last.items.push(item)
      } else {
        blocks.push({ kind: 'ordered-list', items: [item] })
      }
      continue
    }

    const unordered = matchUnorderedList(trimmed)
    if (unordered) {
      const last = blocks[blocks.length - 1]
      const item = { segments: parseInlineSegments(unordered) }
      if (last && last.kind === 'unordered-list') {
        last.items.push(item)
      } else {
        blocks.push({ kind: 'unordered-list', items: [item] })
      }
      continue
    }

    blocks.push({ kind: 'paragraph', segments: parseInlineSegments(trimmed) })
  }
  return blocks
}

/** 解析题干文本：区分短标题与长场景/结构化题干，并输出段落与列表块。 */
export function parseQuestionPrompt(source: string | null | undefined): ParsedQuestionPrompt {
  const raw = (source ?? '').replace(/\r\n?/g, '\n').trim()
  if (!raw) {
    return { mode: 'short', raw: '', leadTitle: null, blocks: [] }
  }

  const hasNewline = raw.includes('\n')
  const singleLineList = !hasNewline && isListLine(raw)
  const isShort = !hasNewline && !singleLineList && raw.length <= SHORT_TITLE_MAX_LENGTH

  if (isShort) {
    return {
      mode: 'short',
      raw,
      leadTitle: null,
      blocks: [{ kind: 'paragraph', segments: parseInlineSegments(raw) }],
    }
  }

  const lines = raw.split('\n')
  let leadTitle: PromptInlineSegment[] | null = null
  let bodyStartIndex = 0

  const firstLine = (lines[0] ?? '').trim()
  const secondLineIsBlank = lines.length >= 3 && (lines[1] ?? '').trim() === ''
  const hasContentAfterBlank = secondLineIsBlank && lines.slice(2).some((line) => line.trim().length > 0)

  if (
    firstLine &&
    firstLine.length <= LEAD_TITLE_MAX_LENGTH &&
    !isListLine(firstLine) &&
    hasContentAfterBlank
  ) {
    leadTitle = parseInlineSegments(firstLine)
    bodyStartIndex = 2
  }

  const blocks = parseLinesToBlocks(lines.slice(bodyStartIndex))
  return {
    mode: 'long',
    raw,
    leadTitle,
    blocks,
  }
}

/** 清洗列表卡片中的题干文本：折叠连续换行与多余空白，避免多段长题干撑坏列表布局。 */
export function formatPromptPreview(source: string | null | undefined): string {
  if (!source) return ''
  if (!isHtmlAnswer(source)) return source.replace(/\s+/g, ' ').trim()
  // 使用惰性模板提取可读文字，不挂载 DOM、不执行脚本或加载资源。
  const template = document.createElement('template')
  template.innerHTML = source
  template.content.querySelectorAll('script, style, title, meta, link, base, noscript, template, iframe, object, embed, [hidden]').forEach((node) => node.remove())
  template.content.querySelectorAll('p, div, section, article, h1, h2, h3, h4, h5, h6, li, br, tr, td, th, pre, blockquote').forEach((node) => node.after(document.createTextNode(' ')))
  return (template.content.textContent ?? '').replace(/\s+/g, ' ').trim()
}