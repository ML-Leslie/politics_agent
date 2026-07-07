/** 消息角色 */
export type MessageRole = 'user' | 'assistant'

/** 单条消息 */
export interface Message {
  id: string
  role: MessageRole
  content: string
  createdAt: string
}

/** 对话列表项 */
export interface Conversation {
  conversationId: string
  title: string
  messageCount: number
  updatedAt: string
}

/** 对话详情（含消息列表） */
export interface ConversationDetail {
  conversationId: string
  title: string
  messages: Message[]
  createdAt: string
}

/** POST /api/chat/stream 请求体 */
export interface ChatRequest {
  question: string
  useKnowledgeBase: boolean
  conversationId?: string
}

/** API 统一响应包装 */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
}
