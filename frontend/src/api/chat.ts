import type { ApiResult, Conversation, ConversationDetail } from '../types'

const BASE = '/api/chat'

/**
 * SSE 流式聊天。
 * 后端返回 text/event-stream，Spring WebFlux 将 Flux<String> 序列化为 SSE 格式。
 * 调用方通过 onChunk 回调逐块接收文本。
 */
export async function streamChat(
  question: string,
  useKnowledgeBase: boolean,
  conversationId: string | null,
  onChunk: (text: string) => void,
  onDone: (finalConversationId: string) => void,
  onError: (error: string) => void,
): Promise<void> {
  try {
    const response = await fetch(`${BASE}/stream`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        question,
        useKnowledgeBase,
        conversationId: conversationId ?? undefined,
      }),
    })

    if (!response.ok) {
      onError(`请求失败 (${response.status})`)
      return
    }

    const reader = response.body!.getReader()
    const decoder = new TextDecoder()
    let buffer = ''

    while (true) {
      const { done, value } = await reader.read()
      if (done) break

      buffer += decoder.decode(value, { stream: true })

      // 解析 SSE 格式: "data: <text>\n\n"
      const lines = buffer.split('\n')
      // 最后一行可能不完整，保留到下次处理
      buffer = lines.pop() ?? ''

      for (const line of lines) {
        if (line.startsWith('data:')) {
          const text = line.slice(5)
          // SSE 标准：如果 data: 后有空格，去掉
          onChunk(text.startsWith(' ') ? text.slice(1) : text)
        } else if (line.trim() !== '') {
          // 非标准格式：直接把行内容作为文本块
          onChunk(line)
        }
      }
    }

    // 处理缓冲区剩余内容
    if (buffer.trim()) {
      if (buffer.startsWith('data:')) {
        const text = buffer.slice(5)
        onChunk(text.startsWith(' ') ? text.slice(1) : text)
      } else {
        onChunk(buffer)
      }
    }

    // 从响应头或其他途径获取 conversationId（后端可能返回 X-Conversation-Id 头）
    // 如果没有则用请求中的，都没有则生成
    const returnedCid = response.headers.get('X-Conversation-Id')
    onDone(returnedCid ?? conversationId ?? crypto.randomUUID())
  } catch (err) {
    onError(err instanceof Error ? err.message : '网络异常')
  }
}

/** 获取对话列表 */
export async function fetchConversations(): Promise<Conversation[]> {
  const res = await fetch(`${BASE}/conversations`)
  const json: ApiResult<Conversation[]> = await res.json()
  return json.data ?? []
}

/** 获取对话详情（含消息） */
export async function fetchConversation(conversationId: string): Promise<ConversationDetail> {
  const res = await fetch(`${BASE}/conversations/${conversationId}`)
  const json: ApiResult<ConversationDetail> = await res.json()
  if (json.code !== 200) throw new Error(json.message)
  return json.data
}

/** 删除对话 */
export async function deleteConversation(conversationId: string): Promise<void> {
  await fetch(`${BASE}/conversations/${conversationId}`, { method: 'DELETE' })
}
