/** 条目详情页固定题干的高度通过根节点 CSS 变量共享，目录栏与锚点跳转据此避让。 */
const ENTRY_STEM_VAR = '--entry-stem-h'

export function setEntryStemHeight(height: number) {
  document.documentElement.style.setProperty(ENTRY_STEM_VAR, `${Math.max(0, Math.round(height))}px`)
}

export function clearEntryStemHeight() {
  document.documentElement.style.removeProperty(ENTRY_STEM_VAR)
}

/** 固定题干当前占用的高度（px），没有固定题干时为 0。 */
export function entryStemOffset(): number {
  return Number.parseFloat(getComputedStyle(document.documentElement).getPropertyValue(ENTRY_STEM_VAR)) || 0
}