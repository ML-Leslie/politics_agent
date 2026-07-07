import { useState, useCallback, useEffect } from 'react'
import type { Conversation, Message as MessageType } from './types'
import { streamChat, fetchConversations, fetchConversation } from './api/chat'
import Sidebar from './components/Sidebar'
import ChatArea from './components/ChatArea'

function generateId(): string {
  return crypto.randomUUID()
}

export default function App() {
  const [conversations, setConversations] = useState<Conversation[]>([])
  const [activeCid, setActiveCid] = useState<string | null>(null)
  const [messages, setMessages] = useState<MessageType[]>([])
  const [isStreaming, setIsStreaming] = useState(false)
  const [useKB, setUseKB] = useState(false)
  // 用于控制 ChatArea 的 key，切换对话时强制重建以重置 textarea 高度
  const [chatKey, setChatKey] = useState(0)

  // 加载对话列表
  const loadConversations = useCallback(async () => {
    try {
      const list = await fetchConversations()
      setConversations(list)
    } catch {
      // 后端未启动时静默失败
    }
  }, [])

  useEffect(() => {
    loadConversations()
  }, [loadConversations])

  // 选择对话，加载历史消息
  const selectConversation = useCallback(async (cid: string) => {
    setActiveCid(cid)
    try {
      const detail = await fetchConversation(cid)
      setMessages(detail.messages ?? [])
    } catch {
      setMessages([])
    }
    setChatKey(k => k + 1)
  }, [])

  // 新建对话
  const newConversation = useCallback(() => {
    setActiveCid(null)
    setMessages([])
    setChatKey(k => k + 1)
  }, [])

  // 发送消息
  const sendMessage = useCallback(async (question: string) => {
    if (!question.trim() || isStreaming) return

    const cid = activeCid

    // 追加用户消息到界面
    const userMsg: MessageType = {
      id: generateId(),
      role: 'user',
      content: question.trim(),
      createdAt: new Date().toISOString(),
    }
    const aiMsg: MessageType = {
      id: generateId(),
      role: 'assistant',
      content: '',
      createdAt: new Date().toISOString(),
    }
    setMessages(prev => [...prev, userMsg, aiMsg])
    setIsStreaming(true)

    await streamChat(
      question.trim(),
      useKB,
      cid,
      // onChunk: 逐块追加到 AI 消息
      (text) => {
        setMessages(prev => {
          const updated = [...prev]
          const last = updated[updated.length - 1]
          if (last && last.role === 'assistant') {
            updated[updated.length - 1] = { ...last, content: last.content + text }
          }
          return updated
        })
      },
      // onDone: 流结束，刷新对话列表
      (finalCid) => {
        setIsStreaming(false)
        if (!activeCid && finalCid) {
          setActiveCid(finalCid)
        }
        loadConversations()
      },
      // onError
      (error) => {
        setIsStreaming(false)
        setMessages(prev => {
          const updated = [...prev]
          const last = updated[updated.length - 1]
          if (last && last.role === 'assistant') {
            updated[updated.length - 1] = {
              ...last,
              content: last.content || `【错误】${error}`,
            }
          }
          return updated
        })
      },
    )
  }, [activeCid, useKB, isStreaming, loadConversations])

  return (
    <div className="app">
      <Sidebar
        conversations={conversations}
        activeCid={activeCid}
        onSelect={selectConversation}
        onNewChat={newConversation}
      />
      <ChatArea
        key={chatKey}
        messages={messages}
        isStreaming={isStreaming}
        useKB={useKB}
        onToggleKB={setUseKB}
        onSend={sendMessage}
      />
    </div>
  )
}
