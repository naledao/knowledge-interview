import axios from 'axios'
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { getRandomQuestion } from '../api/knowledge'

/**
 * 随手回顾：向后端随机请求一篇知识条目并跳转到详情页。
 * 首页与条目详情页共用，统一处理加载中、失败和知识库为空的提示。
 */
export function useRandomQuestion() {
  const router = useRouter()
  const loading = ref(false)
  const errorMessage = ref('')

  async function goRandom(excludeId?: number) {
    if (loading.value) return
    loading.value = true
    errorMessage.value = ''
    try {
      const { id } = await getRandomQuestion(excludeId)
      await router.push(`/entries/${id}`)
      window.scrollTo({ top: 0 })
    } catch (error) {
      const empty = axios.isAxiosError(error) && error.response?.status === 404
      errorMessage.value = empty ? '暂无知识条目' : '随手回顾加载失败，请重试'
      if (!empty) console.error('随手回顾加载失败', error)
    } finally {
      loading.value = false
    }
  }

  return { loading, errorMessage, goRandom }
}
