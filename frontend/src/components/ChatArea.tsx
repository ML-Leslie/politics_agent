import { useRef, useEffect } from 'react'
import type { Message as MessageType } from '../types'
import Message from './Message'
import ChatInput from './ChatInput'

interface ChatAreaProps {
  messages: MessageType[]
  isStreaming: boolean
  useKB: boolean
  onToggleKB: (v: boolean) => void
  onSend: (question: string) => void
}

export default function ChatArea({ messages, isStreaming, useKB, onToggleKB, onSend }: ChatAreaProps) {
  const listRef = useRef<HTMLDivElement>(null)

  // 新消息到达时自动滚动到底部
  useEffect(() => {
    if (listRef.current) {
      listRef.current.scrollTo({ top: listRef.current.scrollHeight, behavior: 'smooth' })
    }
  }, [messages])

  const hasMessages = messages.length > 0

  return (
    <div className="chat-main">
      {hasMessages ? (
        <>
          <div className="chat-header">
            <h2>对话</h2>
          </div>
          <div className="message-list" ref={listRef}>
            {messages.map((msg, i) => (
              <Message
                key={msg.id}
                message={msg}
                isStreaming={isStreaming && i === messages.length - 1 && msg.role === 'assistant'}
              />
            ))}
          </div>
        </>
      ) : (
        <div className="empty-state">
          <div className="empty-state-inner">
            <h3>时政材料分析平台</h3>
            <p>
              基于多智能体协作的深度分析系统。
              <br />
              Orchestrator 指挥官调度联网搜索、知识库检索、
              多角度辩论等子 Agent，为您提供多维度、
              有据可查的时政分析。
            </p>
          </div>
        </div>
      )}
      <ChatInput
        onSend={onSend}
        disabled={isStreaming}
        useKB={useKB}
        onToggleKB={onToggleKB}
      />
    </div>
  )
}
